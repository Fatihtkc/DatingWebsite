package com.datingapp.backend.websocket;

import com.datingapp.backend.security.AccessTokenAuthenticator;
import com.datingapp.backend.security.CustomUserDetails;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.RequiredArgsConstructor;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * Whether a chat WebSocket session still belongs to an account that accepts its token (audit 2026-12-22).
 * <p>
 * The access token is checked once, at CONNECT; a socket can stay open for hours after that. Without this, a socket
 * opened before a password change, reset, ban or e-mail change kept sending as the member, could subscribe to more
 * of their conversations and kept receiving every frame, although those changes end "every session" (Phase 5).
 * <ul>
 *   <li>SEND and SUBSCRIBE check the account every time ({@link #isLive(String, CustomUserDetails)}); a refusal
 *       answers with an ERROR frame, after which the server closes the connection.</li>
 *   <li>Frames to a session ({@link #mayReceive(String)}) are checked at most every {@link #RECHECK} per session
 *       (one indexed read by primary key), so a revoked session stops receiving within that time.</li>
 * </ul>
 * Once a session is found revoked it stays revoked. Entries go with the session (disconnect).
 */
@Component
@RequiredArgsConstructor
public class ChatSessionLiveness {

    static final Duration RECHECK = Duration.ofSeconds(15);

    private final AccessTokenAuthenticator accessTokenAuthenticator;
    private final Clock clock;
    private final Map<String, Entry> sessions = new ConcurrentHashMap<>();

    private static final class Entry {
        private final CustomUserDetails principal;
        private volatile long checkedAt;
        private volatile boolean live = true;

        private Entry(CustomUserDetails principal, long checkedAt){
            this.principal = principal;
            this.checkedAt = checkedAt;
        }
    }

    /** CONNECT accepted the token: remember whose session this is. */
    public void opened(String sessionId, CustomUserDetails principal){
        if (sessionId != null && principal != null){
            sessions.put(sessionId, new Entry(principal, clock.millis()));
        }
    }

    /** Checks the account now (SEND, SUBSCRIBE). */
    public boolean isLive(String sessionId, CustomUserDetails principal){
        Entry entry = sessionId == null ? null : sessions.get(sessionId);
        if (entry != null && !entry.live){
            return false;
        }
        boolean live = accessTokenAuthenticator.isStillValid(principal);
        if (entry != null){
            entry.checkedAt = clock.millis();
            entry.live = live;
        }
        return live;
    }

    /** Whether a frame may go to this session; rechecks the account when the last check is older than {@link #RECHECK}. */
    public boolean mayReceive(String sessionId){
        Entry entry = sessionId == null ? null : sessions.get(sessionId);
        if (entry == null){
            return true; // not a chat session opened through CONNECT here (nothing to check against)
        }
        if (!entry.live){
            return false;
        }
        long now = clock.millis();
        if (now - entry.checkedAt >= RECHECK.toMillis()){
            entry.checkedAt = now;
            entry.live = accessTokenAuthenticator.isStillValid(entry.principal);
        }
        return entry.live;
    }

    @EventListener
    public void closed(SessionDisconnectEvent event){
        sessions.remove(event.getSessionId());
    }

    int trackedSessions(){
        return sessions.size();
    }
}
