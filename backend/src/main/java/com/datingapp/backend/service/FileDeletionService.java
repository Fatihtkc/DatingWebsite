package com.datingapp.backend.service;

import java.util.Collection;

/**
 * Durable file deletion (Phase 7, transactional outbox). {@link #schedule} records the files in the caller's
 * transaction; after commit each one is tried at once, and whatever fails is retried by a scheduled job with a
 * growing delay (1, 2, 4 ... minutes, at most a day, {@value #MAX_ATTEMPTS} attempts). A rollback drops the
 * rows, so no file of a change that did not happen is ever deleted.
 */
public interface FileDeletionService {

    int MAX_ATTEMPTS = 10;

    /** Records the files for deletion. Must run inside the transaction that makes them obsolete. */
    void schedule(Collection<String> fileUrls);

    /** One attempt for one row, in its own transaction: removes the row on success, records the failure otherwise. */
    void attempt(Long deletionId);

    /** Retries every row that is due. Called by the scheduler; returns how many were tried. */
    int retryDue();
}
