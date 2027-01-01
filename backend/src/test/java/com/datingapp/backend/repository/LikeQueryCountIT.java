package com.datingapp.backend.repository;

import com.datingapp.backend.dto.like.UserLikeDTO;
import com.datingapp.backend.dto.match.MatchDTO;
import com.datingapp.backend.service.LikeService;
import com.datingapp.backend.service.MatchService;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-12-24: "my likes" and "matches" read each listed member with its own SELECT while mapping the page (an N+1
 * bounded by the page size: 7 extra user reads for one seeded member). The members are fetched with the page now.
 * The test counts SELECT statements on its own connection (one transaction: JPA and JdbcTemplate share it).
 */
@MySqlIntegrationTest
@Transactional
class LikeQueryCountIT {

    private static final int OTHERS = 8;

    @Autowired private LikeService likeService;
    @Autowired private MatchService matchService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private long me;

    @BeforeEach
    void members(){
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        me = insertUser("me", suffix);
        List<Long> others = new ArrayList<>();
        for (int i = 0; i < OTHERS; i++){
            others.add(insertUser("o" + i, suffix));
        }
        for (long other : others){
            jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", me, other, other, me);
            jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(me, other), Math.max(me, other));
        }
        entityManager.clear();
    }

    @Test
    void aPageOfLikesReadsItsMembersWithThePage(){
        long before = selects();
        Page<UserLikeDTO> page = likeService.getLikesByLiker(me, PageRequest.of(0, 20));
        long used = selects() - before;

        assertThat(page.getContent()).hasSize(OTHERS);
        assertThat(page.getContent()).allSatisfy(like -> assertThat(like.getLikedUser().getFirstName()).startsWith("o"));
        assertThat(used).as("SELECTs for %d likes (was one more per like)", OTHERS).isLessThanOrEqualTo(3);
    }

    @Test
    void aPageOfMatchesReadsItsMembersWithThePage(){
        long before = selects();
        Page<MatchDTO> page = matchService.getMatchesForUser(me, PageRequest.of(0, 20));
        long used = selects() - before;

        assertThat(page.getContent()).hasSize(OTHERS);
        assertThat(page.getContent()).allSatisfy(match -> assertThat(match.getUser().getFirstName()).startsWith("o"));
        assertThat(used).as("SELECTs for %d matches (was one more per match)", OTHERS).isLessThanOrEqualTo(3);
    }

    private long selects(){
        return jdbc.queryForObject("SHOW SESSION STATUS LIKE 'Com_select'", (rs, n) -> rs.getLong(2));
    }

    private long insertUser(String who, String suffix){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement("INSERT INTO users (birth_date, username, email, password, first_name, last_name, "
                + "approved, banned, confirmed, personality_score, role, location_point) VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', b'1', b'0', b'0', 0, "
                + "'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))", Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, "lq_" + who + "_" + suffix);
            ps.setString(2, "lq-" + who + "-" + suffix + "@example.test");
            ps.setString(3, who);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}
