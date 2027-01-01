package com.datingapp.backend.dto.message;

/**
 * Sent to the sender's own /user/queue/errors when a STOMP send fails (F8: failures are no longer silent).
 * clientMessageId echoes the id the client gave the message (null when the payload could not be read), so the
 * client can mark exactly that message as not sent.
 *
 * Codes: VALIDATION_FAILED, NOT_FOUND (no such conversation, not a member, or a block), NOT_MATCHED,
 * RECIPIENT_UNAVAILABLE, SENDER_BANNED, RATE_LIMITED, INTERNAL_ERROR.
 */
public record ChatErrorDTO(String code, String message, String clientMessageId){
}
