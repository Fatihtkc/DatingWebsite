package com.datingapp.backend.service;

import com.datingapp.backend.dto.like.UserLikeDTO;
import com.datingapp.backend.dto.match.MatchDTO;
import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 6a (S5) against MySQL: a member sees and acts on another member only if that member is approved, not
 * banned, and not blocked in either direction, on every member-facing path (profile, list, likes, matches,
 * new likes, new matches). Rolled back after each test.
 */
@MySqlIntegrationTest
@Transactional
class MemberVisibilityIT {

    @Autowired private UserService userService;
    @Autowired private LikeService likeService;
    @Autowired private MatchService matchService;
    @Autowired private JdbcTemplate jdbc;

    private long viewer;
    private long visible;
    private long unapproved;
    private long banned;
    private long blockedByViewer;
    private long blockedViewer;

    @BeforeEach
    void createPeople(){
        viewer = insertUser("viewer", true, false);
        visible = insertUser("visible", true, false);
        unapproved = insertUser("unapproved", false, false);
        banned = insertUser("banned", true, true);
        blockedByViewer = insertUser("blocked_by_viewer", true, false);
        blockedViewer = insertUser("blocked_viewer", true, false);
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", viewer, blockedByViewer);
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", blockedViewer, viewer);
    }

    @Test
    void aProfileIsVisibleOnlyUnderTheRule(){
        PublicProfileDTO profile = userService.getUserById(visible, viewer);
        assertThat(profile.getId()).isEqualTo(visible);
        assertThat(profile.getAge()).isNotNull();

        for(long hidden : hidden()){
            assertThatThrownBy(() -> userService.getUserById(hidden, viewer)).as("id %d", hidden)
                .isInstanceOf(UserNotFoundException.class);
        }
        assertThat(userService.getUserById(viewer, viewer).getId()).as("everyone sees themselves").isEqualTo(viewer);
    }

    @Test
    void theProfileListShowsOnlyVisibleMembersAndNeverTheViewer(){
        Set<Long> ids = Set.copyOf(userService.getVisibleProfiles(viewer, PageRequest.of(0, 100)).getContent().stream()
            .map(PublicProfileDTO::getId).toList());

        assertThat(ids).contains(visible).doesNotContain(viewer).doesNotContainAnyElementsOf(hidden());
    }

    @Test
    void likesOfHiddenMembersAreHiddenAndCountedCorrectly(){
        for(long target : List.of(visible, unapproved, banned, blockedByViewer, blockedViewer)){
            jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6))", viewer, target);
        }

        var page = likeService.getLikesByLiker(viewer, PageRequest.of(0, 20));

        assertThat(page.getContent()).extracting(like -> like.getLikedUser().getId()).containsExactly(visible);
        assertThat(page.getTotalElements()).as("the count query applies the same rule").isEqualTo(1);
        assertThat(page.getContent()).extracting(UserLikeDTO::getLikedUser).allSatisfy(user -> assertThat(user.getAge()).isNotNull());
    }

    @Test
    void matchesWithHiddenMembersAreHidden(){
        insertMatch(viewer, visible);
        insertMatch(viewer, banned);
        insertMatch(viewer, unapproved);

        var page = matchService.getMatchesForUser(viewer, PageRequest.of(0, 20));

        assertThat(page.getContent()).extracting(match -> match.getUser().getId()).containsExactly(visible);
        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).extracting(MatchDTO::getUser).allSatisfy(user -> assertThat(user.getAge()).isNotNull());
    }

    @Test
    void nobodyCanLikeOrMatchAHiddenMember(){
        assertThatThrownBy(() -> likeService.addLike(viewer, banned)).isInstanceOf(UserNotFoundException.class);
        assertThatThrownBy(() -> likeService.addLike(viewer, unapproved)).isInstanceOf(UserNotFoundException.class);

        // Mutual likes from before the ban must not become a match.
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6))", viewer, banned);
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6))", banned, viewer);
        assertThatThrownBy(() -> matchService.createMatch(viewer, banned)).isInstanceOf(UserNotFoundException.class);
    }

    private List<Long> hidden(){
        return List.of(unapproved, banned, blockedByViewer, blockedViewer);
    }

    private void insertMatch(long a, long b){
        jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(a, b), Math.max(a, b));
    }

    private long insertUser(String name, boolean approved, boolean isBanned){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO users (birth_date, username, email, password, approved, banned, confirmed, personality_score, role, location_point) "
                    + "VALUES ('1990-05-17', ?, ?, 'not-a-real-hash', ?, ?, b'0', 0, 'USER', ST_SRID(POINT(29.0, 41.0), 4326))",
                Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, "mv_" + name);
            ps.setString(2, "mv-" + name.replace('_', '-') + "@example.test");
            ps.setBoolean(3, approved);
            ps.setBoolean(4, isBanned);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}
