package com.datingapp.backend.service;

/**
 * Deletes a member's account by anonymisation (Phase 8, the owner's decision): the users row stays as a tombstone
 * without personal data, so complaints and moderation records keep pointing at an account; everything else that
 * belongs to the member goes. One transaction; photo files are deleted after commit through the outbox.
 */
public interface AccountDeletionService {

    /**
     * Requires the current password. Idempotent: an account already deleted answers normally and nothing
     * changes (its password is random by then, so it is not checked again).
     */
    void deleteAccount(Long userId, String password);
}
