package com.datingapp.backend.exception;

/**
 * Correct credentials for a banned account. Thrown only after the password has been checked, so it reveals
 * nothing to someone who does not know the password. Mapped to 403 ACCOUNT_BANNED.
 */
public class AccountBannedException extends RuntimeException{

    public static final String MESSAGE = "This account has been suspended.";

    /** Null for a ban from before reasons were recorded. */
    private final com.datingapp.backend.enums.BanReason reason;

    public AccountBannedException(com.datingapp.backend.enums.BanReason reason){
        super(reason == null ? MESSAGE : MESSAGE + " Reason: " + reason.getText());
        this.reason = reason;
    }

    public com.datingapp.backend.enums.BanReason getReason(){
        return reason;
    }
}
