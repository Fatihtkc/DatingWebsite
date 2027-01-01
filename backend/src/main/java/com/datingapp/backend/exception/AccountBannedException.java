package com.datingapp.backend.exception;

/**
 * Correct credentials for a banned account. Thrown only after the password has been checked, so it reveals
 * nothing to someone who does not know the password. Mapped to 403 ACCOUNT_BANNED.
 */
public class AccountBannedException extends RuntimeException{

    public static final String MESSAGE = "This account has been suspended.";

    public AccountBannedException(){
        super(MESSAGE);
    }
}
