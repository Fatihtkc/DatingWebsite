package com.datingapp.backend.service;

import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.records.NearbyFilter;
import com.datingapp.backend.support.MySqlIntegrationTest;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Passes and the order of Discover, with the real queries. Everyone stands on one spot far from other tests. Rolled back. */
@MySqlIntegrationTest
@Transactional
class RecommendationIT {

    @Autowired private DiscoverService discoverService;
    @Autowired private LikeService likeService;
    @Autowired private MatchService matchService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private long me;

    @BeforeEach
    void createMe(){
        me = member("me", "MALE", "NON_SMOKER");
    }

    @Test
    void aPassHidesSomeoneForThirtyDaysAndCanBeTakenBack(){
        long ann = member("ann", "FEMALE", "NON_SMOKER");

        discoverService.pass(me, ann);
        discoverService.pass(me, ann); // again: only the time moves
        assertThat(shown()).doesNotContain(ann);

        discoverService.undoPass(me, ann);
        assertThat(shown()).contains(ann);

        discoverService.pass(me, ann);
        jdbc.update("UPDATE user_passes SET passed_at = NOW(6) - INTERVAL 29 DAY WHERE passer_id = ?", me);
        assertThat(shown()).doesNotContain(ann);
        jdbc.update("UPDATE user_passes SET passed_at = NOW(6) - INTERVAL 31 DAY WHERE passer_id = ?", me);
        assertThat(shown()).contains(ann);
    }

    @Test
    void aPassIsPrivateToItsMemberAndOnlyPossibleOnVisiblePeople(){
        long ann = member("ann", "FEMALE", "NON_SMOKER");
        discoverService.pass(me, ann);
        assertThat(ids(ann)).as("they still see the member").contains(me);

        jdbc.update("UPDATE users SET banned = TRUE WHERE id = ?", ann);
        assertThatThrownBy(() -> discoverService.pass(me, ann)).isInstanceOf(UserNotFoundException.class);
        assertThatThrownBy(() -> discoverService.pass(me, me)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aLikeReplacesAPassAndAPassNeverReplacesALike(){
        long ann = member("ann", "FEMALE", "NON_SMOKER");
        discoverService.pass(me, ann);
        likeService.addLike(me, ann);
        entityManager.flush();
        discoverService.pass(me, ann);

        assertThat(passes(me, ann)).isZero();
    }

    @Test
    void whoeverUnmatchesDoesNotMeetThePersonAgainRightAway(){
        long ann = member("ann", "FEMALE", "NON_SMOKER");
        likeService.addLike(me, ann);
        likeService.addLike(ann, me);
        Long match = matchService.createMatch(me, ann).getId();
        entityManager.flush();

        matchService.deleteMatch(match, me);

        assertThat(shown()).doesNotContain(ann);
        assertThat(ids(ann)).as("the other one may still find them").contains(me);
    }

    @Test
    void theOrderFollowsTasteAndMutualInterest(){
        // The viewer likes non-smoking women and passes on smokers.
        for (int i = 0; i < 8; i++){
            like(me, member("liked" + i, "FEMALE", "NON_SMOKER"));
            pass(me, member("passed" + i, "MALE", "REGULAR"));
        }
        long unlikely = member("unlikely", "MALE", "REGULAR");
        long fits = member("fits", "FEMALE", "NON_SMOKER");
        long fitsAndLikesMe = member("mutual", "FEMALE", "NON_SMOKER");
        like(fitsAndLikesMe, me);

        assertThat(shown()).containsSubsequence(fitsAndLikesMe, fits, unlikely);
        assertThat(discoverService.recommend(me, 5, NearbyFilter.NONE, 1)).extracting(NearbyUserDTO::getId).containsExactly(fitsAndLikesMe);
    }

    @Test
    void someoneLikedByPeopleWithTheSameTasteMovesUp(){
        long shared = member("shared", "FEMALE", "NON_SMOKER");
        like(me, shared);
        long plain = member("plain", "FEMALE", "NON_SMOKER");
        long recommended = member("recommended", "FEMALE", "NON_SMOKER");
        for (int i = 0; i < 10; i++){
            long peer = member("peer" + i, "MALE", "NON_SMOKER");
            like(peer, shared);
            like(peer, recommended);
        }

        assertThat(shown()).containsSubsequence(recommended, plain);
    }

    // ------------------------------------------------------------------ helpers

    private List<Long> shown(){
        return ids(me);
    }

    private List<Long> ids(long viewer){
        return discoverService.recommend(viewer, 5, NearbyFilter.NONE, 50).stream().map(NearbyUserDTO::getId).toList();
    }

    private int passes(long from, long to){
        return jdbc.queryForObject("SELECT COUNT(*) FROM user_passes WHERE passer_id = ? AND passed_id = ?", Integer.class, from, to);
    }

    private void like(long from, long to){
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6))", from, to);
    }

    private void pass(long from, long to){
        jdbc.update("INSERT INTO user_passes (passer_id, passed_id, passed_at) VALUES (?, ?, NOW(6))", from, to);
    }

    private long member(String name, String gender, String smoke){
        jdbc.update("INSERT INTO users (birth_date, username, email, password, first_name, gender, smoke, approved, banned, role, location_point) "
            + "VALUES ('1995-01-01', ?, ?, 'not-a-real-hash', 'Test', ?, ?, b'1', b'0', 'USER', ST_SRID(POINT(-45.0, 15.0), 4326))",
            "rec_" + name, "rec-" + name + "@example.test", gender, smoke);
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, "rec_" + name);
    }
}
