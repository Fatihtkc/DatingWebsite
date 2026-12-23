package com.datingapp.backend.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A file that must be deleted from the upload folder (Phase 7, transactional outbox). Written in the same
 * transaction as the change that makes the file obsolete (a rejected photo, replaced photos, a deleted account,
 * complaint or staff photo), so the database never forgets a file that should go. Removed once the file is gone.
 */
@Entity
@Table(name = "file_deletions", indexes = @Index(name = "idx_file_deletions_due", columnList = "next_attempt_at"))
@Getter
@Setter
@NoArgsConstructor
public class FileDeletion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "file_url", nullable = false, length = 500)
    private String fileUrl;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    /** The exception type of the last failure (no message: it could contain paths). */
    @Column(name = "last_error", length = 200)
    private String lastError;
}
