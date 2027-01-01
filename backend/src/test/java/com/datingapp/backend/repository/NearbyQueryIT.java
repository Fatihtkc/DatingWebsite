package com.datingapp.backend.repository;

import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.support.MySqlIntegrationTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Phase 3 (location privacy) against MySQL's own spherical distance: the nearby search starts from the
 * caller's stored location, reports whole kilometres rounded up (at least 1), keeps radius membership
 * consistent with the reported value, orders by that value, and excludes blocked, unapproved and banned
 * people. Rolled back after each test.
 *
 * Offsets are along a meridian: MySQL's sphere (radius 6,370,986 m) gives about 111.195 km per degree of
 * latitude, so 0.001° ≈ 0.11 km, 0.02° ≈ 2.22 km, 0.04° ≈ 4.45 km, 0.085° ≈ 9.45 km and 0.5° ≈ 55.6 km.
 */
@MySqlIntegrationTest
@Transactional
class NearbyQueryIT {

    private static final double LAT = 41.0;
    private static final double LON = 29.0;

    @Autowired
    private UserService userService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    private long me;
    private long veryClose;
    private long twoKm;
    private long fourKm;
    private long nineKm;
    private long farAway;

    @BeforeEach
    void createPeople(){
        me = insertUser("me", LAT, true, false);
        veryClose = insertUser("very_close", LAT + 0.001, true, false);
        twoKm = insertUser("two_km", LAT + 0.02, true, false);
        fourKm = insertUser("four_km", LAT + 0.04, true, false);
        nineKm = insertUser("nine_km", LAT + 0.085, true, false);
        farAway = insertUser("far_away", LAT + 0.5, true, false);
    }

    @Test
    void reportsWholeKilometresRoundedUpAndAtLeastOne(){
        Map<Long, Integer> distances = search(50);

        assertThat(distances).containsEntry(veryClose, 1)   // 0.11 km -> 1, never 0
            .containsEntry(twoKm, 3)                       // 2.22 km -> 3
            .containsEntry(fourKm, 5)                      // 4.45 km -> 5
            .containsEntry(nineKm, 10)                     // 9.45 km -> 10
            .doesNotContainKey(farAway)                    // 55.6 km is outside 50
            .doesNotContainKey(me);
    }

    @Test
    void radiusMembershipAgreesWithTheReportedDistance(){
        // fourKm is reported as 5 km: it must be outside a 4 km radius and inside a 5 km one, so the
        // radius cannot be used to learn more than the reported whole kilometre.
        assertThat(search(4)).doesNotContainKey(fourKm).containsKeys(veryClose, twoKm);
        assertThat(search(5)).containsEntry(fourKm, 5);
    }

    @Test
    void ordersByTheRoundedDistanceThenIdAndIgnoresAClientSort(){
        long alsoOneKm = insertUser("also_close", LAT - 0.002, true, false); // 0.22 km -> 1, larger id

        List<Long> order = userService.getNearbyUsers(me, 50, PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "id")))
            .getContent().stream().map(NearbyUserDTO::getId).filter(ours()::contains).toList();

        // Same rounded distance: ordered by id, not by who is really closer.
        assertThat(order).containsExactly(veryClose, alsoOneKm, twoKm, fourKm, nineKm);
    }

    @Test
    void excludesBlockedUnapprovedAndBannedPeopleInBothBlockDirections(){
        long unapproved = insertUser("unapproved", LAT + 0.01, false, false);
        long banned = insertUser("banned", LAT + 0.01, true, true);
        long blockedByMe = insertUser("blocked_by_me", LAT + 0.01, true, false);
        long blockedMe = insertUser("blocked_me", LAT + 0.01, true, false);
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", me, blockedByMe);
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", blockedMe, me);

        assertThat(search(50)).doesNotContainKeys(unapproved, banned, blockedByMe, blockedMe).containsKey(veryClose);
    }

    @Test
    void theCentreFollowsTheStoredLocationAndIsStoredWithThreeDecimals(){
        // Move "me" next to farAway: it is now about 0.11 km away and the others are ~45-55 km away.
        userService.updateLocation(me, LAT + 0.4994999, LON + 0.0000004);
        entityManager.flush(); // the JPA change must reach MySQL before the JDBC read below (a commit does this in production)

        Map<String, Object> stored = jdbc.queryForMap(
            "SELECT ST_Latitude(location_point) AS lat, ST_Longitude(location_point) AS lon FROM users WHERE id = ?", me);
        assertThat(((Number) stored.get("lat")).doubleValue()).isCloseTo(41.499, within(1e-9));
        assertThat(((Number) stored.get("lon")).doubleValue()).isCloseTo(29.0, within(1e-9));

        Map<Long, Integer> distances = search(10);
        assertThat(distances).containsEntry(farAway, 1).doesNotContainKeys(veryClose, twoKm, fourKm, nineKm);
    }

    // ------------------------------------------------------------------ helpers

    private Map<Long, Integer> search(int radiusKm){
        Set<Long> ours = ours();
        return userService.getNearbyUsers(me, radiusKm, PageRequest.of(0, 50)).getContent().stream()
            .filter(dto -> ours.contains(dto.getId()) || dto.getId() == me)
            .collect(java.util.stream.Collectors.toMap(NearbyUserDTO::getId, NearbyUserDTO::getDistance));
    }

    /** Ids created by this test, so rows from any other test in the shared container never interfere. */
    private Set<Long> ours(){
        return Set.copyOf(jdbc.queryForList("SELECT id FROM users WHERE username LIKE 'nq\\_%'", Long.class));
    }

    private long insertUser(String name, double latitude, boolean approved, boolean banned){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO users (birth_date, username, email, password, approved, banned, confirmed, personality_score, role, location_point) "
                    + "VALUES ('1990-01-01', ?, ?, 'not-a-real-hash', ?, ?, b'0', 0, 'USER', ST_SRID(POINT(?, ?), 4326))",
                Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, "nq_" + name);
            ps.setString(2, "nq-" + name.replace('_', '-') + "@example.test");
            ps.setBoolean(3, approved);
            ps.setBoolean(4, banned);
            ps.setDouble(5, LON);
            ps.setDouble(6, latitude);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}
