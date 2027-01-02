package com.datingapp.backend.enums;

/** What a login still owes after the right password. */
public enum LoginStep {
    /** A code from the authenticator app, or a recovery code. */
    TOTP,
    /** Staff without two-step verification: they set it up before they get in. */
    TOTP_SETUP,
    /** A code sent by e-mail: somebody is guessing this account's password and the browser is not a known one. */
    EMAIL_CODE
}
