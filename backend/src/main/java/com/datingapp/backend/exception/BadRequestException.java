package com.datingapp.backend.exception;

/**
 * F12: a 400 whose message is written for the person who made the request ("Only JPG and PNG images are
 * supported.", "You cannot block yourself."), so it reaches them. Same status and code as before (400
 * INVALID_REQUEST); only the text is no longer replaced by the generic one.
 *
 * It extends IllegalArgumentException so every caller and test that expects one keeps working. A plain
 * IllegalArgumentException (anything not written for users, or thrown by a library) still answers with the
 * generic text, because its message can carry internals.
 */
public class BadRequestException extends IllegalArgumentException {

    public BadRequestException(String message){
        super(message);
    }
}
