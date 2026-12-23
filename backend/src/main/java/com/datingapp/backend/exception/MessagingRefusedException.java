package com.datingapp.backend.exception;

/**
 * Sending a message (text over STOMP or a photo over REST) was refused for a reason the sender may know:
 * REST answers 403 MESSAGING_NOT_ALLOWED, STOMP sends the code to the sender's /user/queue/errors.
 * The message never names the other member's state (banned, unapproved, deleted): all of those are
 * RECIPIENT_UNAVAILABLE.
 */
public class MessagingRefusedException extends RuntimeException{

    public enum Reason {
        /** The two are no longer matched: the conversation is read-only. */
        NOT_MATCHED("You are no longer matched, so this conversation is read-only."),
        /** The other member can no longer receive messages (banned, unapproved, deleted or blocked). */
        RECIPIENT_UNAVAILABLE("This person can't receive messages right now."),
        /** The sender's own account is banned. */
        SENDER_BANNED("Your account can't send messages.");

        private final String message;

        Reason(String message){
            this.message = message;
        }

        public String message(){
            return message;
        }
    }

    private final Reason reason;

    public MessagingRefusedException(Reason reason){
        super(reason.message());
        this.reason = reason;
    }

    public Reason getReason(){
        return reason;
    }
}
