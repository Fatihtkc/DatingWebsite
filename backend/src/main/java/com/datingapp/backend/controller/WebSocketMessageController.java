package com.datingapp.backend.controller;

import com.datingapp.backend.dto.message.ChatErrorDTO;
import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.exception.MessagingRefusedException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.MessageService;
import com.datingapp.backend.websocket.WebSocketRateLimiter;

import jakarta.validation.Valid;

import java.security.Principal;
import java.util.regex.Pattern;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

/**
 * STOMP SEND /app/sendMessage. The saved message goes to /topic/conversations/{id}. Since F8 a failure is no
 * longer silent: the sender's own session gets a {@link ChatErrorDTO} on /user/queue/errors (never another
 * session or member), with the clientMessageId of the message that failed. The connection stays open.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class WebSocketMessageController {

    public static final String ERROR_QUEUE = "/queue/errors";

    private static final Pattern CLIENT_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    private final com.datingapp.backend.websocket.ConversationBroadcaster broadcaster;
    private final MessageService messageService;
    private final WebSocketRateLimiter webSocketRateLimiter;

    /** A send that failed, with the client's id for that message. */
    static final class SendFailedException extends RuntimeException {
        private final String clientMessageId;

        SendFailedException(RuntimeException cause, String clientMessageId){
            super(cause);
            this.clientMessageId = clientMessageId;
        }
    }

    @MessageMapping("/sendMessage")
    public void receiveMessage(@Payload @Valid SendMessageDTO message, Principal principal){

        CustomUserDetails user = (CustomUserDetails) ((Authentication) principal).getPrincipal();

        GetMessageDTO saved;
        try{
            // 20 messages per 10 s per member. Checked here (not in the channel interceptor) so that going over
            // the limit answers on the error queue instead of an ERROR frame that ends the connection.
            if (!webSocketRateLimiter.isAllowed(user.getId())){
                throw new RateLimitedException();
            }
            saved = messageService.saveMessage(user, message);
        } catch (RuntimeException e){
            throw new SendFailedException(e, message.getClientMessageId());
        }

        broadcaster.send(saved.getConversationId(), saved);
    }

    @MessageExceptionHandler(SendFailedException.class)
    @SendToUser(destinations = ERROR_QUEUE, broadcast = false)
    public ChatErrorDTO handleSendFailure(SendFailedException failure){
        return toError((RuntimeException) failure.getCause(), failure.clientMessageId);
    }

    /** The payload broke a DTO rule (empty, too long, missing field): nothing was saved. */
    @MessageExceptionHandler(MethodArgumentNotValidException.class)
    @SendToUser(destinations = ERROR_QUEUE, broadcast = false)
    public ChatErrorDTO handleInvalidPayload(MethodArgumentNotValidException invalid){
        String clientMessageId = null;
        if (invalid.getBindingResult() != null && invalid.getBindingResult().getTarget() instanceof SendMessageDTO dto
                && dto.getClientMessageId() != null && CLIENT_ID.matcher(dto.getClientMessageId()).matches()){
            clientMessageId = dto.getClientMessageId();
        }
        return new ChatErrorDTO("VALIDATION_FAILED", "The message is empty or too long.", clientMessageId);
    }

    /** Anything else (for example an unreadable payload): a generic answer, details only in the log. */
    @MessageExceptionHandler(Exception.class)
    @SendToUser(destinations = ERROR_QUEUE, broadcast = false)
    public ChatErrorDTO handleOther(Exception e){
        log.warn("STOMP send failed: {}", e.getClass().getSimpleName());
        return new ChatErrorDTO("INTERNAL_ERROR", "Your message could not be sent. Please try again.", null);
    }

    static ChatErrorDTO toError(RuntimeException cause, String clientMessageId){
        if (cause instanceof MessagingRefusedException refused){
            return new ChatErrorDTO(refused.getReason().name(), refused.getMessage(), clientMessageId);
        }
        if (cause instanceof ResourceNotFoundException || cause instanceof UserNotFoundException){
            return new ChatErrorDTO("NOT_FOUND", "This conversation is no longer available.", clientMessageId);
        }
        if (cause instanceof RateLimitedException){
            return new ChatErrorDTO("RATE_LIMITED", "You're sending messages too quickly. Please wait a moment.", clientMessageId);
        }
        if (cause instanceof FieldValidationException invalid){
            return new ChatErrorDTO("VALIDATION_FAILED", invalid.getMessage(), clientMessageId);
        }
        if (cause instanceof AccessDeniedException){
            return new ChatErrorDTO("NOT_ALLOWED", "You can't send this message.", clientMessageId);
        }
        log.error("STOMP send failed unexpectedly", cause);
        return new ChatErrorDTO("INTERNAL_ERROR", "Your message could not be sent. Please try again.", clientMessageId);
    }

    /** Over the per-member message limit. */
    static final class RateLimitedException extends RuntimeException {
        RateLimitedException(){
            super("Too many messages.");
        }
    }
}
