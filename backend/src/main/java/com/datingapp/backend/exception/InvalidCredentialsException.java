package com.datingapp.backend.exception;

/**
 * Login failed: unknown e-mail or wrong password. One exception and one message for both, so the response
 * never tells which part was wrong. Mapped to 401 INVALID_CREDENTIALS.
 */
public class InvalidCredentialsException extends RuntimeException{

    public static final String MESSAGE = "Invalid email or password.";

    public InvalidCredentialsException(){
        super(MESSAGE);
    }
}
