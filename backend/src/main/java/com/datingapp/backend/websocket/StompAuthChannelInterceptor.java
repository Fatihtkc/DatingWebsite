package com.datingapp.backend.websocket;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.AccessTokenAuthenticator;

import lombok.RequiredArgsConstructor;

import java.util.regex.Pattern;
import java.util.regex.Matcher;

import org.springframework.lang.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;


@Component
@RequiredArgsConstructor 
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final Pattern CONVERSATION_TOPIC = Pattern.compile("^/topic/conversations/(\\d+)$");
    /** F8: a member's own send errors (WebSocketMessageController); the broker resolves it per session. */
    public static final String ERROR_QUEUE = "/user/queue/errors";

    private final AccessTokenAuthenticator accessTokenAuthenticator;
    private final ConversationRepository conversationRepository;
    private final ChatSessionLiveness liveness;

    @Override
    public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel){

        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

         if(accessor == null){
            throw new AccessDeniedException("Invalid STOMP message.");
        }
        StompCommand command = accessor.getCommand();

        if (StompCommand.CONNECT.equals(command)){
            authenticate(accessor);
        }

        if (StompCommand.SUBSCRIBE.equals(command)){
            authorizeSubscription(accessor);
        }

        if (StompCommand.SEND.equals(command)){
            authorizeSend(accessor);
        }

        return message;
    }

    private void authenticate(StompHeaderAccessor accessor){

        String authHeader = accessor.getFirstNativeHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")){
            throw new IllegalArgumentException("Authorization header is missing or invalid.");
        }

        String token = authHeader.substring(7);

        // Same rules as the HTTP filter: own table, same e-mail, same token version, not banned.
        CustomUserDetails userDetails = accessTokenAuthenticator.authenticate(token)
            .orElseThrow(() -> new IllegalArgumentException("Invalid or expired token."));

        // Chat is for members only. Ids repeat across the account tables, so a moderator or manager whose id equals
        // a member's would otherwise pass the membership checks below as that member.
        if (userDetails.getRole() != Role.USER){
            throw new AccessDeniedException("Chat is for members only.");
        }

        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken( userDetails, null, userDetails.getAuthorities());

        accessor.setUser(authentication);
        liveness.opened(accessor.getSessionId(), userDetails);
    }

    /**
     * Audit 2026-12-22: the token was checked only at CONNECT, so a socket opened before a password change, reset,
     * ban or e-mail change kept acting as the member. Every SUBSCRIBE and SEND checks the account again; a refusal
     * is an ERROR frame, and the server closes the connection after it (the client reconnects with a fresh token,
     * which a revoked session cannot get).
     */
    private CustomUserDetails requireLiveSession(StompHeaderAccessor accessor){
        CustomUserDetails principal = (CustomUserDetails) ((Authentication) accessor.getUser()).getPrincipal();
        if (!liveness.isLive(accessor.getSessionId(), principal)){
            throw new AccessDeniedException("This session has ended. Please sign in again.");
        }
        return principal;
    }

    private void authorizeSubscription(StompHeaderAccessor accessor){

        if(accessor.getUser() == null){
            throw new AccessDeniedException("Authentication required.");
        }

        String destination = accessor.getDestination();

        if(destination == null){
            throw new IllegalArgumentException("Subscription destination is required.");
        }

        if (ERROR_QUEUE.equals(destination)){
            return;
        }

        Matcher matcher = CONVERSATION_TOPIC.matcher(destination);

        if(!matcher.matches()){
            throw new IllegalArgumentException("Invalid subscription destination.");
        }

        Long conversationId = Long.valueOf(matcher.group(1));

        CustomUserDetails principal = requireLiveSession(accessor);

        // Phase 9: a member, and no block between the two (an unmatched member may still listen: read-only).
        boolean isMember = conversationRepository.existsAccessibleByIdAndUserId(conversationId, principal.getId());

        if(!isMember){
            throw new IllegalArgumentException("You are not a member of this conversation.");
        }
    }

    private void authorizeSend(StompHeaderAccessor accessor){

        if (accessor.getUser() == null){
            throw new IllegalArgumentException("Authentication required.");
        }

        String destination = accessor.getDestination();

        if (!"/app/sendMessage".equals(destination)){
            throw new IllegalArgumentException("Invalid message destination.");
        }

        requireLiveSession(accessor);

        // The per-member message limit is applied in WebSocketMessageController (answered on the error queue).
    }
}