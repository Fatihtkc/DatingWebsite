package com.datingapp.backend.exception;

/**
 * A refresh token that cannot be used: unknown, expired, already used or revoked, or belonging to an account
 * that is locked or no longer exists. Every case carries the same message and maps to the same
 * 401 INVALID_REFRESH_TOKEN, so the response reveals nothing about the token or the account.
 */
public class InvalidRefreshTokenException extends RuntimeException{

    public static final String MESSAGE = "Your session has expired. Please log in again.";

    public InvalidRefreshTokenException(){
        super(MESSAGE);
    }
}
