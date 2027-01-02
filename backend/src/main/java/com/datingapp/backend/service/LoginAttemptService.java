package com.datingapp.backend.service;

/**
 * Failed passwords of the last 15 minutes. {@code source} is where a guess came from: the known browser it was made
 * in, or else the client address.
 */
public interface LoginAttemptService {

    void recordAttempt(String email, String source, String ip, boolean successful);

    /** Five failures for this e-mail from this source, or fifteen from this address for any e-mail. */
    boolean isLocked(String email, String source, String ip);

    /** Many failures for this e-mail from anywhere. Nobody is locked out for that; an unknown browser needs an e-mailed code. */
    boolean isUnderAttack(String email);
}
