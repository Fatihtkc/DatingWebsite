package com.datingapp.backend.service;

import com.datingapp.backend.enums.Role;

/**
 * One e-mail, one account, across the users, moderators and managers tables (root issue S3).
 *
 * Since Phase 6b the database enforces it: every account has a row in {@code account_emails}, whose primary key
 * is the normalised address. Account creation, e-mail changes and deletion must call {@link #register},
 * {@link #change} and {@link #release} in the same transaction as the account write; if two creations race,
 * the second one's insert fails and it gets 409 DUPLICATE_RESOURCE. The read checks below remain as a fast,
 * friendly first answer.
 */
public interface AccountEmailService {

    /** Whether any account uses this e-mail (normalised; registry and the three tables). */
    boolean isInUse(String email);

    /** Whether an account other than this one (table and id) uses this e-mail. */
    boolean isInUseByAnotherAccount(String email, Role accountType, Long accountId);

    /** Claims the address for a new account. Throws UniqueConstraintViolationException if it is taken. */
    void register(String email, Role accountType, Long accountId);

    /** Moves the account to a new address. Throws UniqueConstraintViolationException if it is taken. */
    void change(Role accountType, Long accountId, String newEmail);

    /** Frees the address of a deleted account. */
    void release(Role accountType, Long accountId);
}
