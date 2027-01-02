package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.BanAppealDTO;
import com.datingapp.backend.dto.PendingImageDTO;
import com.datingapp.backend.enums.BanReason;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.CodedException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.model.User;
import com.datingapp.backend.records.AppealDecidedEvent;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.BanAppealService;
import com.datingapp.backend.service.ModerationService;
import com.datingapp.backend.service.StaffNames;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** V21. The member's row is locked first in every change, as a ban and its lifting do, so they run one after the other. */
@Service
public class BanAppealServiceImpl implements BanAppealService {

    private static final String LAST_BAN = "(SELECT MAX(id) FROM account_decisions WHERE user_id = %s AND decision = 'BANNED')";

    private record Row(Long id, String message, LocalDateTime createdAt, PendingImageDTO.Owner user, BanReason reason, LocalDateTime bannedAt, StaffNames.Key bannedBy) {}

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final ModerationService moderationService;
    private final StaffNames staffNames;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** {@code moderationService} calls back {@link #banLifted}. */
    public BanAppealServiceImpl(JdbcTemplate jdbc, UserRepository userRepository, @Lazy ModerationService moderationService, StaffNames staffNames,
            ApplicationEventPublisher events, Clock clock){
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.moderationService = moderationService;
        this.staffNames = staffNames;
        this.events = events;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void submit(Long userId, String message){
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (!user.isBanned()){
            throw new CodedException(HttpStatus.CONFLICT, "NOT_BANNED", "This account isn't suspended. You can log in.");
        }
        boolean appealed = jdbc.queryForObject("""
            SELECT COUNT(*) FROM ban_appeals a LEFT JOIN account_decisions d ON d.id = %s
            WHERE a.user_id = ? AND (d.id IS NULL OR a.created_at >= d.decided_at)
            """.formatted(LAST_BAN.formatted("a.user_id")), Long.class, userId) > 0;
        if (appealed){
            throw new CodedException(HttpStatus.CONFLICT, "ALREADY_APPEALED", "You have already appealed this suspension. We email you the decision.");
        }
        jdbc.update("INSERT INTO ban_appeals (user_id, message, status, created_at) VALUES (?, ?, 'OPEN', ?)", userId, message.trim(), LocalDateTime.now(clock));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BanAppealDTO> queue(Pageable pageable){
        List<Row> rows = jdbc.query("""
            SELECT a.id, a.message, a.created_at, u.id AS user_id, u.username, u.first_name, u.ban_reason, d.decided_at, d.reviewer_type, d.reviewer_id
            FROM ban_appeals a JOIN users u ON u.id = a.user_id LEFT JOIN account_decisions d ON d.id = %s
            WHERE a.status = 'OPEN' ORDER BY a.id LIMIT ? OFFSET ?
            """.formatted(LAST_BAN.formatted("a.user_id")), (row, n) -> {
                String reason = row.getString("ban_reason");
                String reviewer = row.getString("reviewer_type");
                return new Row(row.getLong("id"), row.getString("message"), row.getObject("created_at", LocalDateTime.class),
                    new PendingImageDTO.Owner(row.getLong("user_id"), row.getString("username"), row.getString("first_name")),
                    reason == null ? null : BanReason.valueOf(reason), row.getObject("decided_at", LocalDateTime.class),
                    reviewer == null ? null : new StaffNames.Key(Role.valueOf(reviewer), row.getLong("reviewer_id")));
            }, pageable.getPageSize(), pageable.getOffset());
        var names = staffNames.load(rows.stream().map(Row::bannedBy).filter(Objects::nonNull).toList());
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM ban_appeals WHERE status = 'OPEN'", Long.class);
        return new PageImpl<>(rows.stream().map(row -> new BanAppealDTO(row.id(), row.message(), row.createdAt(), row.user(), row.reason(), row.bannedAt(),
            row.bannedBy() == null ? null : names.apply(row.bannedBy()))).toList(), pageable, total);
    }

    @Override
    @Transactional
    public void accept(Long appealId, CustomUserDetails staff){
        User user = lockOwner(appealId);
        moderationService.liftBan(user.getId(), staff); // closes the appeal
    }

    @Override
    @Transactional
    public void reject(Long appealId, CustomUserDetails staff){
        User user = lockOwner(appealId);
        boolean ownBan = staff.getRole() == Role.MODERATOR && jdbc.queryForObject(
            "SELECT COUNT(*) FROM account_decisions WHERE id = %s AND reviewer_type = ? AND reviewer_id = ?".formatted(LAST_BAN.formatted("?")),
            Long.class, user.getId(), staff.getRole().name(), staff.getId()) > 0;
        if (ownBan){
            throw new CodedException(HttpStatus.CONFLICT, "OWN_DECISION", "You banned this member, so somebody else has to decide to keep the ban. You can lift it.");
        }
        close(user.getId(), user.getEmail(), false, staff);
    }

    @Override
    @Transactional
    public void banLifted(Long userId, String email, CustomUserDetails staff){
        close(userId, email, true, staff);
    }

    /** At most one is open, because there is one per ban. */
    private void close(Long userId, String email, boolean accepted, CustomUserDetails staff){
        int closed = jdbc.update("UPDATE ban_appeals SET status = ?, reviewer_type = ?, reviewer_id = ?, decided_at = ? WHERE user_id = ? AND status = 'OPEN'",
            accepted ? "ACCEPTED" : "REJECTED", staff.getRole().name(), staff.getId(), LocalDateTime.now(clock), userId);
        if (closed > 0){
            events.publishEvent(new AppealDecidedEvent(email, accepted,
                jdbc.queryForObject("SELECT language FROM users WHERE id = ?", String.class, userId)));
        }
    }

    /** The banned member behind an open appeal. */
    private User lockOwner(Long appealId){
        Long userId = jdbc.queryForList("SELECT user_id FROM ban_appeals WHERE id = ?", Long.class, appealId).stream().findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("Appeal not found"));
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("Appeal not found"));
        // FOR UPDATE reads the current row, not this transaction's earlier snapshot.
        if (!"OPEN".equals(jdbc.queryForObject("SELECT status FROM ban_appeals WHERE id = ? FOR UPDATE", String.class, appealId))){
            throw new CodedException(HttpStatus.CONFLICT, "CONFLICT", "Somebody has already decided this appeal.");
        }
        return user;
    }
}
