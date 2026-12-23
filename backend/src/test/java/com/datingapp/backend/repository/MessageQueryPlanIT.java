package com.datingapp.backend.repository;

import com.datingapp.backend.model.Message;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Audit 2026-12-22: the conversation list's "newest message per conversation" query made MySQL read the whole
 * messages table for every request (EXPLAIN type ALL; 5,593 rows on the seeded stack). The test counts full-scan row
 * reads (Handler_read_rnd_next) on its own connection: inside one transaction JPA and JdbcTemplate share it.
 */
@MySqlIntegrationTest
@Transactional
class MessageQueryPlanIT {

    @Autowired private MessageRepository messages;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @Test
    void theNewestMessageOfEachConversationIsFoundWithoutScanningEveryMessage(){
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        long ann = insertUser("ann", suffix);
        long bob = insertUser("bob", suffix);
        long cara = insertUser("cara", suffix);
        long first = insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')", ann, bob);
        long second = insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')", ann, cara);
        long other = insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')", bob, cara);
        long newestFirst = 0;
        long newestSecond = 0;
        for (int i = 0; i < 400; i++){
            long conversation = i % 3 == 0 ? first : i % 3 == 1 ? second : other;
            long sender = conversation == other ? bob : ann;
            long id = insert("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES (?, ?, ?, NOW(6), b'0', b'0')",
                conversation, sender, "message " + i);
            if (conversation == first) newestFirst = id;
            if (conversation == second) newestSecond = id;
        }
        entityManager.clear();

        long before = fullScanReads();
        List<Message> latest = messages.findLatestByConversationIds(List.of(first, second));
        long scanned = fullScanReads() - before;

        Map<Long, Long> byConversation = latest.stream().collect(Collectors.toMap(m -> m.getConversation().getId(), Message::getId));
        assertThat(byConversation).containsExactlyInAnyOrderEntriesOf(Map.of(first, newestFirst, second, newestSecond));
        assertThat(scanned).as("rows read by full scans (the old query read every message: 400+)").isLessThan(50);
        assertThat(messages.findLatestByConversationIds(List.of())).isEmpty();
    }

    private long fullScanReads(){
        return jdbc.queryForObject("SHOW SESSION STATUS LIKE 'Handler_read_rnd_next'", (rs, n) -> rs.getLong(2));
    }

    private long insertUser(String who, String suffix){
        return insert("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, confirmed, "
                + "personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            "plan_" + who + "_" + suffix, "plan-" + who + "-" + suffix + "@example.test", who);
    }

    private long insert(String sql, Object... args){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++){
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}
