package com.datingapp.backend.websocket;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.AccessTokenAuthenticator;
import com.datingapp.backend.security.CustomUserDetails;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Audit 2026-12-22: frames stop reaching a chat session whose account no longer accepts its token. */
class ChatSessionLivenessTest {

    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-12-22T12:00:00Z");

        @Override public ZoneId getZone(){ return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone){ return this; }
        @Override public Instant instant(){ return now; }

        void advanceSeconds(long seconds){ now = now.plusSeconds(seconds); }
    }

    private final AccessTokenAuthenticator authenticator = mock(AccessTokenAuthenticator.class);
    private final MovableClock clock = new MovableClock();
    private final ChatSessionLiveness liveness = new ChatSessionLiveness(authenticator, clock);
    private final CustomUserDetails ann = new CustomUserDetails(5L, "ann@example.test", "x", Role.USER, false, 3);

    @Test
    void aRevokedSessionStopsReceivingWithinTheRecheckTimeAndStaysRevoked(){
        when(authenticator.isStillValid(ann)).thenReturn(true);
        liveness.opened("s1", ann);
        assertThat(liveness.mayReceive("s1")).isTrue();
        verify(authenticator, times(0)).isStillValid(ann); // just checked at CONNECT

        when(authenticator.isStillValid(ann)).thenReturn(false); // password changed
        clock.advanceSeconds(ChatSessionLiveness.RECHECK.toSeconds() - 1);
        assertThat(liveness.mayReceive("s1")).as("within the recheck time: no database read per frame").isTrue();

        clock.advanceSeconds(1);
        assertThat(liveness.mayReceive("s1")).isFalse();

        when(authenticator.isStillValid(ann)).thenReturn(true);
        clock.advanceSeconds(ChatSessionLiveness.RECHECK.toSeconds());
        assertThat(liveness.mayReceive("s1")).as("never live again").isFalse();
        assertThat(liveness.isLive("s1", ann)).isFalse();
    }

    @Test
    void sendAndSubscribeCheckTheAccountEveryTime(){
        when(authenticator.isStillValid(ann)).thenReturn(true, false);
        liveness.opened("s1", ann);

        assertThat(liveness.isLive("s1", ann)).isTrue();
        assertThat(liveness.isLive("s1", ann)).isFalse();
        assertThat(liveness.mayReceive("s1")).as("a refused SEND also stops the frames at once").isFalse();
    }

    @Test
    void theOutboundInterceptorDropsOnlyMessageFramesOfARevokedSession(){
        when(authenticator.isStillValid(ann)).thenReturn(false);
        liveness.opened("s1", ann);
        liveness.isLive("s1", ann);
        ChatOutboundLivenessInterceptor interceptor = new ChatOutboundLivenessInterceptor(liveness);
        MessageChannel channel = mock(MessageChannel.class);

        assertThat(interceptor.preSend(frame(SimpMessageType.MESSAGE, "s1"), channel)).isNull();
        assertThat(interceptor.preSend(frame(SimpMessageType.MESSAGE, "other"), channel)).as("another session").isNotNull();
        assertThat(interceptor.preSend(frame(SimpMessageType.CONNECT_ACK, "s1"), channel)).as("not a MESSAGE").isNotNull();
    }

    @Test
    void aClosedSessionIsForgotten(){
        liveness.opened("s1", ann);
        Message<byte[]> close = frame(SimpMessageType.DISCONNECT, "s1");
        liveness.closed(new SessionDisconnectEvent(this, close, "s1", CloseStatus.NORMAL));
        assertThat(liveness.trackedSessions()).isZero();
    }

    private static Message<byte[]> frame(SimpMessageType type, String sessionId){
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(type);
        accessor.setSessionId(sessionId);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
