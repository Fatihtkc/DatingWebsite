package com.datingapp.backend.service.impl;

import com.datingapp.backend.exception.InvalidPasswordException;
import com.datingapp.backend.service.DataExportService;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The member's own data (GDPR access and portability). Other people appear by username only, and only where the member
 * chose them (likes, passes, blocks) or both see each other (matches, conversations); what others wrote, who likes the
 * member, who reported them and which staff member decided are other people's data and stay out. So do secrets.
 */
@Service
@RequiredArgsConstructor
public class DataExportServiceImpl implements DataExportService {

    private static final String PROFILE = """
        SELECT username, email, first_name AS firstName, last_name AS lastName, birth_date AS birthDate, gender, height, body_type AS bodyType, location,
               ST_Latitude(location_point) AS latitude, ST_Longitude(location_point) AS longitude, relationship_type AS relationshipType, smoke, alcohol, diet,
               shorter_bio AS aboutMe, hobbies, favorite_music AS favoriteMusic, weekend_plans AS weekendPlans, language, approved, verified_at AS verifiedAt,
               created_at AS signedUpAt, last_active_at AS lastActiveAt
        FROM users WHERE id = ?""";

    /** Section name to query; each takes the member's id for every placeholder. */
    private static final Map<String, String> SECTIONS = new LinkedHashMap<>();
    static {
        SECTIONS.put("photos", """
            SELECT SUBSTRING_INDEX(image_url, '/', -1) AS file, moderation_status AS status, rejection_reason AS rejectionReason, uploaded_at AS uploadedAt
            FROM user_images WHERE user_id = ? ORDER BY sort_order, id""");
        SECTIONS.put("likes", "SELECT u.username, l.liked_at AS likedAt FROM user_likes l JOIN users u ON u.id = l.liked_id WHERE l.liker_id = ? ORDER BY l.id");
        SECTIONS.put("passes", "SELECT u.username, p.passed_at AS passedAt FROM user_passes p JOIN users u ON u.id = p.passed_id WHERE p.passer_id = ? ORDER BY p.passed_at");
        SECTIONS.put("matches", """
            SELECT u.username, m.matched_at AS matchedAt FROM matches m JOIN users u ON u.id = IF(m.user1_id = ?, m.user2_id, m.user1_id)
            WHERE ? IN (m.user1_id, m.user2_id) ORDER BY m.id""");
        SECTIONS.put("messagesSent", """
            SELECT u.username AS `to`, IF(m.is_image, NULL, m.content) AS text, SUBSTRING_INDEX(m.image_url, '/', -1) AS file, m.sent_at AS sentAt, m.edited_at AS editedAt
            FROM messages m JOIN conversations c ON c.id = m.conversation_id JOIN users u ON u.id = IF(c.user1_id = ?, c.user2_id, c.user1_id)
            WHERE m.sender_id = ? AND m.deleted_at IS NULL ORDER BY m.id""");
        SECTIONS.put("blocks", "SELECT u.username, b.blocked_at AS blockedAt FROM user_blocks b JOIN users u ON u.id = b.blocked_id WHERE b.blocker_id = ? ORDER BY b.id");
        SECTIONS.put("reportsSent", """
            SELECT u.username AS about, c.reason, c.complaint_date AS sentAt, c.status FROM complaints c LEFT JOIN users u ON u.id = c.complained_id
            WHERE c.complainant_id = ? ORDER BY c.id""");
        SECTIONS.put("verifications", """
            SELECT status, pose, submitted_at AS submittedAt, decided_at AS decidedAt, rejection_reason AS rejectionReason
            FROM profile_verifications WHERE user_id = ? ORDER BY id""");
        SECTIONS.put("accountDecisions", "SELECT decision, reason, decided_at AS decidedAt FROM account_decisions WHERE user_id = ? ORDER BY id");
        SECTIONS.put("banAppeals", "SELECT message, status, created_at AS sentAt, decided_at AS decidedAt FROM ban_appeals WHERE user_id = ? ORDER BY id");
        SECTIONS.put("notifications", "SELECT type, title, body, created_at AS createdAt, is_read AS `read` FROM notifications WHERE recipient_id = ? ORDER BY id");
        SECTIONS.put("notificationSettings", """
            SELECT match_notifications_enabled AS matches, message_notifications_enabled AS messages, like_notifications_enabled AS likes
            FROM notification_settings WHERE user_id = ?""");
        SECTIONS.put("pushDevices", "SELECT created_at AS addedAt, last_seen_at AS lastSeenAt FROM push_devices WHERE user_id = ? ORDER BY id");
    }

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper json;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public Export export(Long userId, String password){
        if (!passwordEncoder.matches(password, jdbc.queryForObject("SELECT password FROM users WHERE id = ?", String.class, userId))){
            throw new InvalidPasswordException("The password is incorrect.");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("exportedAt", LocalDateTime.now(clock));
        data.put("profile", jdbc.queryForMap(PROFILE, userId));
        SECTIONS.forEach((section, sql) ->
            data.put(section, jdbc.queryForList(sql, Stream.generate(() -> userId).limit(sql.chars().filter(c -> c == '?').count()).toArray())));

        List<String> files = jdbc.queryForList("""
            SELECT SUBSTRING_INDEX(image_url, '/', -1) FROM user_images WHERE user_id = ? AND moderation_status <> 'REJECTED'
            UNION SELECT SUBSTRING_INDEX(image_url, '/', -1) FROM messages WHERE sender_id = ? AND image_url IS NOT NULL
            """, String.class, userId, userId).stream().filter(Objects::nonNull).toList();
        return new Export(json.writerWithDefaultPrettyPrinter().writeValueAsBytes(data), files);
    }
}
