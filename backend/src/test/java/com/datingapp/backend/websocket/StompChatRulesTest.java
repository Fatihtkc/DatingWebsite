package com.datingapp.backend.websocket;

import com.datingapp.backend.dto.message.ChatErrorDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.exception.MessagingRefusedException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.security.AccessTokenAuthenticator;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.MessageService;

import java.time.Clock;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import com.datingapp.backend.controller.WebSocketMessageControllerAccess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** F8: the STOMP rules without a server: who may connect, what may be subscribed, and how send failures are reported. */
class StompChatRulesTest {

    private final AccessTokenAuthenticator authenticator = mock(AccessTokenAuthenticator.class);
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final StompAuthChannelInterceptor interceptor = new StompAuthChannelInterceptor(authenticator, conversations,
        new ChatSessionLiveness(authenticator, Clock.systemUTC()));
    private final MessageChannel channel = mock(MessageChannel.class);

    @BeforeEach
    void sessionsAreLiveUnlessATestSaysOtherwise(){
        when(authenticator.isStillValid(any())).thenReturn(true);
    }

    @Test
    void aSessionWhoseAccountNoLongerAcceptsItsTokenCannotSubscribeOrSend(){
        // Audit 2026-12-22: password change, reset, ban or e-mail change after CONNECT.
        when(conversations.existsAccessibleByIdAndUserId(9L, 5L)).thenReturn(true);
        when(authenticator.isStillValid(any())).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preSend(subscribe("/topic/conversations/9"), channel)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> interceptor.preSend(send("/app/sendMessage"), channel)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void onlyMemberAccountsMayConnect(){
        when(authenticator.authenticate("member")).thenReturn(Optional.of(account(5L, Role.USER)));
        when(authenticator.authenticate("moderator")).thenReturn(Optional.of(account(5L, Role.MODERATOR)));
        when(authenticator.authenticate("manager")).thenReturn(Optional.of(account(5L, Role.MANAGER)));

        assertThat(interceptor.preSend(connect("member"), channel)).isNotNull();
        assertThatThrownBy(() -> interceptor.preSend(connect("moderator"), channel)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> interceptor.preSend(connect("manager"), channel)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aMemberMaySubscribeToTheirOwnErrorQueueAndToConversationsTheyBelongTo(){
        when(conversations.existsAccessibleByIdAndUserId(9L, 5L)).thenReturn(true);

        assertThat(interceptor.preSend(subscribe("/user/queue/errors"), channel)).isNotNull();
        assertThat(interceptor.preSend(subscribe("/topic/conversations/9"), channel)).isNotNull();
        assertThatThrownBy(() -> interceptor.preSend(subscribe("/topic/conversations/10"), channel)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void noOtherDestinationCanBeSubscribed(){
        for (String destination : new String[]{"/queue/errors", "/user/queue/other", "/user/5/queue/errors", "/topic/conversations", "/queue/errors-user1"}){
            assertThatThrownBy(() -> interceptor.preSend(subscribe(destination), channel)).as(destination).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void sendFailuresBecomeErrorsForTheSender(){
        assertThat(WebSocketMessageControllerAccess.toError(new MessagingRefusedException(MessagingRefusedException.Reason.NOT_MATCHED), "c1"))
            .isEqualTo(new ChatErrorDTO("NOT_MATCHED", MessagingRefusedException.Reason.NOT_MATCHED.message(), "c1"));
        assertThat(WebSocketMessageControllerAccess.toError(new ResourceNotFoundException("Conversation not found"), "c2").code()).isEqualTo("NOT_FOUND");
        assertThat(WebSocketMessageControllerAccess.toError(new FieldValidationException("isImage", "Photos are sent with the photo upload."), "c3"))
            .isEqualTo(new ChatErrorDTO("VALIDATION_FAILED", "Photos are sent with the photo upload.", "c3"));
        assertThat(WebSocketMessageControllerAccess.toError(new IllegalStateException("database details"), "c4"))
            .as("no internal detail reaches the client").isEqualTo(new ChatErrorDTO("INTERNAL_ERROR", "Your message could not be sent. Please try again.", "c4"));
    }

    @Test
    void overTheLimitNothingIsSaved(){
        MessageService messages = mock(MessageService.class);
        WebSocketRateLimiter limiter = mock(WebSocketRateLimiter.class);
        when(limiter.isAllowed(5L)).thenReturn(false);
        var controller = WebSocketMessageControllerAccess.controller(mock(ConversationBroadcaster.class), messages, limiter);

        SendMessageDTO dto = new SendMessageDTO(9L, "hi", false, "c9");
        ChatErrorDTO error = WebSocketMessageControllerAccess.sendAndCatch(controller, dto, new UsernamePasswordAuthenticationToken(account(5L, Role.USER), null));

        assertThat(error).isEqualTo(new ChatErrorDTO("RATE_LIMITED", "You're sending messages too quickly. Please wait a moment.", "c9"));
        verifyNoInteractions(messages);
        verify(limiter).isAllowed(5L);
        verify(messages, never()).saveMessage(any(), any());
    }

    private static CustomUserDetails account(long id, Role role){
        return new CustomUserDetails(id, "x@example.test", "x", role, false);
    }

    private static Message<byte[]> connect(String token){
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.addNativeHeader("Authorization", "Bearer " + token);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static Message<byte[]> send(String destination){
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
        accessor.setDestination(destination);
        accessor.setUser(new UsernamePasswordAuthenticationToken(account(5L, Role.USER), null));
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static Message<byte[]> subscribe(String destination){
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination(destination);
        accessor.setUser(new UsernamePasswordAuthenticationToken(account(5L, Role.USER), null));
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
