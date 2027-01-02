package com.datingapp.backend.model;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.enums.StaffActionType;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** V20: one change a manager made to an account, written in the same transaction. Names are copies. */
@Entity
@Table(name = "staff_actions")
@Getter
@Setter
@NoArgsConstructor
public class StaffAction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StaffActionType action;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false)
    private Role targetType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    /** Null for a member. */
    @Column(name = "target_name")
    private String targetName;

    /** A manager's id; null when the server did it (the first manager, seed data). */
    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "actor_name")
    private String actorName;

    @Column(name = "done_at", nullable = false)
    private LocalDateTime doneAt;
}
