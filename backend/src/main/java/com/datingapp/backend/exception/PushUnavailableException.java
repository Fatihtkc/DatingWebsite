package com.datingapp.backend.exception;

/** A push could not be sent (Firebase is off, or FCM refused it): 503 PUSH_UNAVAILABLE. */
public class PushUnavailableException extends RuntimeException {

    public PushUnavailableException(){
        super("Notifications are not available right now.");
    }
}
