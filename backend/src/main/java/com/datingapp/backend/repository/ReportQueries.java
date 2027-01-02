package com.datingapp.backend.repository;

import com.datingapp.backend.dto.stats.TeamReportDTO.QueueType;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.StaffNames;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The aggregates behind the managers' reports. Every table and column name here is a constant of the code, never input. */
@Repository
@RequiredArgsConstructor
public class ReportQueries {

    /** A dated table: its rows are counted per day. */
    public enum Series {
        SIGN_UPS("users", "created_at"),
        LIKES("user_likes", "liked_at"),
        MATCHES("matches", "matched_at"),
        MESSAGES("messages", "sent_at");

        private final String table;
        private final String at;

        Series(String table, String at){
            this.table = table;
            this.at = at;
        }
    }

    public record Waiting(long count, LocalDateTime oldest) {}

    private record QueueSql(String waiting, String arrived, String decided) {}

    /** What waits; when it arrived; and (arrived, decided, reviewer_type, reviewer_id) of every decision. */
    private static final Map<QueueType, QueueSql> QUEUES = Map.of(
        QueueType.MEMBERS, new QueueSql("users WHERE approved = b'0' AND banned = b'0' AND deleted_at IS NULL", "created_at", """
            SELECT u.created_at AS arrived, d.decided_at AS decided, d.reviewer_type, d.reviewer_id
            FROM account_decisions d JOIN users u ON u.id = d.user_id"""),
        QueueType.PHOTOS, new QueueSql("user_images WHERE moderation_status = 'PENDING'", "uploaded_at", """
            SELECT i.uploaded_at AS arrived, r.reviewed_at AS decided, r.reviewer_type, r.reviewer_id
            FROM photo_reviews r LEFT JOIN user_images i ON i.id = r.image_id AND r.previous_status = 'PENDING'"""),
        QueueType.VERIFICATIONS, new QueueSql("profile_verifications WHERE status = 'PENDING'", "submitted_at", """
            SELECT submitted_at AS arrived, decided_at AS decided, reviewer_type, reviewer_id FROM profile_verifications"""),
        QueueType.COMPLAINTS, new QueueSql("complaints WHERE status = 'OPEN'", "complaint_date", """
            SELECT complaint_date AS arrived, resolved_at AS decided, resolved_by_type AS reviewer_type, resolved_by_id AS reviewer_id FROM complaints"""),
        QueueType.APPEALS, new QueueSql("ban_appeals WHERE status = 'OPEN'", "created_at", """
            SELECT created_at AS arrived, decided_at AS decided, reviewer_type, reviewer_id FROM ban_appeals"""));

    private final JdbcTemplate jdbc;

    public Map<LocalDate, Long> perDay(Series series, LocalDate from, LocalDate until){
        Map<LocalDate, Long> result = new HashMap<>();
        jdbc.query("SELECT DATE(%2$s) AS day, COUNT(*) AS n FROM %1$s WHERE %2$s >= ? AND %2$s < ? GROUP BY DATE(%2$s)".formatted(series.table, series.at),
            row -> { result.put(row.getObject("day", LocalDate.class), row.getLong("n")); }, from, until);
        return result;
    }

    public long activeSince(LocalDateTime since){
        return jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL AND last_active_at >= ?", Long.class, since);
    }

    public Waiting waiting(QueueType type){
        QueueSql queue = QUEUES.get(type);
        return jdbc.queryForObject("SELECT COUNT(*) AS n, MIN(%s) AS oldest FROM %s".formatted(queue.arrived(), queue.waiting()), (row, n) -> {
            Timestamp oldest = row.getTimestamp("oldest");
            return new Waiting(row.getLong("n"), oldest == null ? null : oldest.toLocalDateTime());
        });
    }

    public Long medianMinutes(QueueType type, LocalDateTime since){
        List<Double> middle = jdbc.query("""
            SELECT AVG(minutes) AS median FROM (
                SELECT minutes, ROW_NUMBER() OVER (ORDER BY minutes) AS position, COUNT(*) OVER () AS total
                FROM (SELECT TIMESTAMPDIFF(MINUTE, arrived, decided) AS minutes FROM (%s) decision
                      WHERE decided >= ? AND arrived IS NOT NULL AND decided >= arrived) durations
            ) ranked WHERE position IN (FLOOR((total + 1) / 2), CEIL((total + 1) / 2))
            """.formatted(QUEUES.get(type).decided()), (row, n) -> row.getObject("median") == null ? null : row.getDouble("median"), since);
        return middle.get(0) == null ? null : Math.round(middle.get(0));
    }

    public Map<StaffNames.Key, Long> decisionsPerReviewer(QueueType type, LocalDateTime since){
        Map<StaffNames.Key, Long> result = new HashMap<>();
        jdbc.query("SELECT reviewer_type, reviewer_id, COUNT(*) AS n FROM (%s) decision WHERE decided >= ? AND reviewer_id IS NOT NULL GROUP BY reviewer_type, reviewer_id"
                .formatted(QUEUES.get(type).decided()),
            row -> { result.put(new StaffNames.Key(Role.valueOf(row.getString("reviewer_type")), row.getLong("reviewer_id")), row.getLong("n")); }, since);
        return result;
    }
}
