package com.datingapp.backend.repository;

import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.records.NearbyFilter;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * F10 against MySQL: Discover leaves out people the caller already liked, filters by age (completed years, from
 * the application clock), gender and relationship type in the query (so page counts stay right), and returns the
 * approved photos and profile fields of each card. The Phase 3 rules (whole km, exclusions) are in NearbyQueryIT.
 * Everyone stands on the same spot. Rolled back after each test.
 */
@MySqlIntegrationTest
@Transactional
class DiscoverFiltersIT {

    private static final double LAT = 38.0;
    private static final double LON = 27.0;

    @Autowired private UserService userService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Clock clock;

    private LocalDate today;
    private long me;

    @BeforeEach
    void createMe(){
        today = LocalDate.now(clock);
        me = insertUser("me", today.minusYears(30), Gender.MALE, RelationshipType.FRIENDSHIP);
    }

    @Test
    void someoneTheCallerLikedIsLeftOutUntilTheLikeIsGone(){
        long liked = insertUser("liked", today.minusYears(30), Gender.FEMALE, RelationshipType.FRIENDSHIP);
        long likedMe = insertUser("liked_me", today.minusYears(30), Gender.FEMALE, RelationshipType.FRIENDSHIP);
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", me, liked, likedMe, me);

        assertThat(ids(NearbyFilter.NONE)).doesNotContain(liked).as("a like the other way does not hide them").contains(likedMe);

        jdbc.update("DELETE FROM user_likes WHERE liker_id = ? AND liked_id = ?", me, liked);
        assertThat(ids(NearbyFilter.NONE)).contains(liked);
    }

    @Test
    void theAgeRangeUsesCompletedYearsInclusively(){
        long turns25Today = insertUser("a25", today.minusYears(25), Gender.FEMALE, RelationshipType.FRIENDSHIP);
        long turns25Tomorrow = insertUser("a24", today.minusYears(25).plusDays(1), Gender.FEMALE, RelationshipType.FRIENDSHIP);
        long turns31Tomorrow = insertUser("a30", today.minusYears(31).plusDays(1), Gender.FEMALE, RelationshipType.FRIENDSHIP);
        long turned31Today = insertUser("a31", today.minusYears(31), Gender.FEMALE, RelationshipType.FRIENDSHIP);

        assertThat(ids(new NearbyFilter(25, 30, null, null)))
            .contains(turns25Today, turns31Tomorrow)
            .doesNotContain(turns25Tomorrow, turned31Today);
        assertThat(ids(new NearbyFilter(31, null, null, null))).contains(turned31Today).doesNotContain(turns31Tomorrow);
        assertThat(ids(new NearbyFilter(null, 24, null, null))).contains(turns25Tomorrow).doesNotContain(turns25Today);
    }

    @Test
    void genderAndRelationshipTypeFilterInTheQuerySoTheCountIsRight(){
        long woman = insertUser("woman", today.minusYears(28), Gender.FEMALE, RelationshipType.SERIOUS_RELATIONSHIP);
        long otherWoman = insertUser("woman2", today.minusYears(28), Gender.FEMALE, RelationshipType.FRIENDSHIP);
        long man = insertUser("man", today.minusYears(28), Gender.MALE, RelationshipType.SERIOUS_RELATIONSHIP);

        NearbyFilter women = new NearbyFilter(null, null, Gender.FEMALE, null);
        assertThat(ids(women)).contains(woman, otherWoman).doesNotContain(man);
        assertThat(ids(new NearbyFilter(null, null, Gender.FEMALE, RelationshipType.SERIOUS_RELATIONSHIP))).contains(woman).doesNotContain(otherWoman, man);

        // Page totals come from the filtered count query, not from the unfiltered one.
        Page<NearbyUserDTO> onePerPage = userService.getNearbyUsers(me, 5, women, PageRequest.of(0, 1));
        assertThat(onePerPage.getTotalElements()).isEqualTo(countOurs(women));
    }

    @Test
    void cardsCarryTheirApprovedPhotosAndProfileFields(){
        long withPhotos = insertUser("photos", today.minusYears(27), Gender.FEMALE, RelationshipType.FRIENDSHIP);
        jdbc.update("UPDATE users SET height = 170, location = 'Izmir', hobbies = 'sailing', favorite_music = 'jazz', weekend_plans = 'beach' WHERE id = ?", withPhotos);
        jdbc.update("INSERT INTO user_images (user_id, image_url, moderation_status) VALUES (?, '/uploads/11111111-1111-4111-8111-111111111111.jpg', 'APPROVED'),"
            + " (?, '/uploads/22222222-2222-4222-8222-222222222222.jpg', 'PENDING')", withPhotos, withPhotos);

        NearbyUserDTO card = userService.getNearbyUsers(me, 5, NearbyFilter.NONE, PageRequest.of(0, 50)).getContent().stream()
            .filter(dto -> dto.getId() == withPhotos).findFirst().orElseThrow();

        assertThat(card.getImages()).extracting("imageUrl").containsExactly("/uploads/11111111-1111-4111-8111-111111111111.jpg");
        assertThat(card.getHeight()).isEqualTo(170.0);
        assertThat(card.getLocation()).isEqualTo("Izmir");
        assertThat(card.getHobbies()).isEqualTo("sailing");
        assertThat(card.getFavoriteMusic()).isEqualTo("jazz");
        assertThat(card.getWeekendPlans()).isEqualTo("beach");
        assertThat(card.getAge()).isEqualTo(27);
    }

    @Test
    void anImpossibleAgeRangeIsRefused(){
        assertThatThrownBy(() -> userService.getNearbyUsers(me, 5, new NearbyFilter(40, 30, null, null), PageRequest.of(0, 20)))
            .isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> userService.getNearbyUsers(me, 5, new NearbyFilter(17, null, null, null), PageRequest.of(0, 20)))
            .isInstanceOf(FieldValidationException.class);
    }

    // ------------------------------------------------------------------ helpers

    private List<Long> ids(NearbyFilter filter){
        Set<Long> ours = ours();
        return userService.getNearbyUsers(me, 5, filter, PageRequest.of(0, 50)).getContent().stream()
            .map(NearbyUserDTO::getId).filter(ours::contains).toList();
    }

    private long countOurs(NearbyFilter filter){
        Page<NearbyUserDTO> all = userService.getNearbyUsers(me, 5, filter, PageRequest.of(0, 50));
        assertThat(all.getContent().stream().map(NearbyUserDTO::getId).allMatch(ours()::contains))
            .as("no other test's people on this spot").isTrue();
        return all.getTotalElements();
    }

    private Set<Long> ours(){
        return Set.copyOf(jdbc.queryForList("SELECT id FROM users WHERE username LIKE 'df\\_%'", Long.class));
    }

    private long insertUser(String name, LocalDate birthDate, Gender gender, RelationshipType relationshipType){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO users (birth_date, username, email, password, gender, relationship_type, approved, banned, confirmed, personality_score, role, location_point) "
                    + "VALUES (?, ?, ?, 'not-a-real-hash', ?, ?, b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(?, ?), 4326))",
                Statement.RETURN_GENERATED_KEYS);
            ps.setDate(1, Date.valueOf(birthDate));
            ps.setString(2, "df_" + name);
            ps.setString(3, "df-" + name.replace('_', '-') + "@example.test");
            ps.setString(4, gender.name());
            ps.setString(5, relationshipType.name());
            ps.setDouble(6, LON);
            ps.setDouble(7, LAT);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}
