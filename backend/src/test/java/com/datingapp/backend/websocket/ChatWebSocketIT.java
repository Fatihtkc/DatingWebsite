package com.datingapp.backend.websocket;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.PushNotificationService;
import com.datingapp.backend.support.MySqlTestcontainersConfig;

import java.lang.reflect.Type;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F8 over a real WebSocket: a failed send is reported to the sender's own /user/queue/errors (with the client's
 * message id) instead of being silent, the connection survives it, nobody else hears about it, the message rate
 * limit answers there too, and only member accounts may connect (ids repeat across the account tables).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(MySqlTestcontainersConfig.class)
class ChatWebSocketIT {

    private static final String PREFIX = "f8ws_";

    @LocalServerPort private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @MockitoBean private PushNotificationService pushService;

    private String suffix;
    private long ann;
    private long bob;
    private long cara;
    private long matched;   // Ann and Bob
    private long readOnly;  // Ann and Cara, no match
    private long others;    // Bob and Cara: Ann is not a member
    private WebSocketStompClient client;

    @BeforeEach
    void setUp(){
        removeTestData();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ann = insertUser("ann");
        bob = insertUser("bob");
        cara = insertUser("cara");
        matched = conversation(ann, bob, true);
        readOnly = conversation(ann, cara, false);
        others = conversation(bob, cara, true);
        client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
    }

    @AfterEach
    void removeTestData(){
        if (client != null){
            client.stop();
        }
        jdbc.update("DELETE FROM moderators WHERE email LIKE 'f8ws-%'");
        jdbc.update("DELETE FROM users WHERE username LIKE 'f8ws\\_%'");
    }

    @Test
    void aGoodMessageIsBroadcastWithTheClientsId() throws Exception {
        StompSession session = connect(token(ann, "ann"));
        BlockingQueue<Map<String, Object>> topic = subscribe(session, "/topic/conversations/" + matched);
        BlockingQueue<Map<String, Object>> errors = subscribe(session, "/user/queue/errors");

        send(session, matched, "hello", false, "c-1");

        Map<String, Object> message = topic.poll(10, TimeUnit.SECONDS);
        assertThat(message).isNotNull().containsEntry("content", "hello").containsEntry("clientMessageId", "c-1");
        assertThat(errors.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void refusalsGoToTheSendersErrorQueueOnlyAndTheConnectionStaysOpen() throws Exception {
        StompSession annSession = connect(token(ann, "ann"));
        BlockingQueue<Map<String, Object>> errors = subscribe(annSession, "/user/queue/errors");
        StompSession bobSession = connect(token(bob, "bob"));
        BlockingQueue<Map<String, Object>> bobErrors = subscribe(bobSession, "/user/queue/errors");

        send(annSession, readOnly, "after the unmatch", false, "c-1");
        assertThat(errors.poll(10, TimeUnit.SECONDS)).containsEntry("code", "NOT_MATCHED").containsEntry("clientMessageId", "c-1");

        send(annSession, others, "not my conversation", false, "c-2");
        assertThat(errors.poll(10, TimeUnit.SECONDS)).containsEntry("code", "NOT_FOUND").containsEntry("clientMessageId", "c-2");

        send(annSession, matched, "", false, "c-3");
        assertThat(errors.poll(10, TimeUnit.SECONDS)).containsEntry("code", "VALIDATION_FAILED").containsEntry("clientMessageId", "c-3");

        send(annSession, matched, "/uploads/" + UUID.randomUUID() + ".jpg", true, "c-4");
        assertThat(errors.poll(10, TimeUnit.SECONDS)).containsEntry("code", "VALIDATION_FAILED").containsEntry("clientMessageId", "c-4");

        assertThat(bobErrors.poll(1, TimeUnit.SECONDS)).as("never another member's errors").isNull();
        assertThat(count("messages WHERE sender_id = ?", ann)).isZero();

        // Still connected: a valid message goes through.
        BlockingQueue<Map<String, Object>> topic = subscribe(annSession, "/topic/conversations/" + matched);
        send(annSession, matched, "still here", false, "c-5");
        assertThat(topic.poll(10, TimeUnit.SECONDS)).containsEntry("clientMessageId", "c-5");
    }

    @Test
    void goingOverTheMessageLimitIsReportedWithoutClosingTheConnection() throws Exception {
        StompSession session = connect(token(ann, "ann"));
        BlockingQueue<Map<String, Object>> errors = subscribe(session, "/user/queue/errors");
        BlockingQueue<Map<String, Object>> topic = subscribe(session, "/topic/conversations/" + matched);

        for (int i = 0; i < 21; i++){
            send(session, matched, "message " + i, false, "r-" + i);
        }

        // The inbound channel handles frames on several threads, so which one is over the limit is not fixed.
        Map<String, Object> error = errors.poll(10, TimeUnit.SECONDS);
        assertThat(error).containsEntry("code", "RATE_LIMITED");
        assertThat((String) error.get("clientMessageId")).startsWith("r-");
        for (int i = 0; i < 20; i++){
            assertThat(topic.poll(10, TimeUnit.SECONDS)).as("message %d", i).isNotNull();
        }
        assertThat(errors.poll(1, TimeUnit.SECONDS)).as("exactly one over the limit, no other failure").isNull();
        assertThat(count("messages WHERE sender_id = ?", ann)).isEqualTo(20);
        assertThat(session.isConnected()).isTrue();
    }

    @Test
    void aStaffAccountWithAMembersIdCannotConnect() throws Exception {
        String email = "f8ws-mod-" + suffix + "@example.test";
        jdbc.update("INSERT INTO moderators (id, email, phone, password, role) VALUES (?, ?, ?, 'x', 'MODERATOR')", ann, email, "+93" + suffix);
        BlockingQueue<StompHeaders> errorFrames = new LinkedBlockingQueue<>();

        CompletableFuture<StompSession> attempt = connectAsync(jwtUtil.generateJwtToken(new CustomUserDetails(ann, email, "x", Role.MODERATOR, false, 0)), errorFrames);

        assertThat(errorFrames.poll(10, TimeUnit.SECONDS)).as("an ERROR frame instead of CONNECTED").isNotNull();
        assertThat(attempt.isDone() && !attempt.isCompletedExceptionally()).as("never connected").isFalse();
    }

    @Test
    void noOtherQueueCanBeSubscribed() throws Exception {
        BlockingQueue<StompHeaders> errorFrames = new LinkedBlockingQueue<>();
        StompSession session = connectAsync(token(ann, "ann"), errorFrames).get(10, TimeUnit.SECONDS);

        session.subscribe("/queue/errors", new Frames(new LinkedBlockingQueue<>()));

        assertThat(errorFrames.poll(10, TimeUnit.SECONDS)).as("the raw broker queue is refused").isNotNull();
    }

    /**
     * Audit 2026-12-22: the token was checked only at CONNECT, so a socket opened before a password change, reset or
     * ban kept sending as the member and could subscribe to more of their conversations. Every SEND and SUBSCRIBE now
     * checks that the session's account still accepts the token it connected with (same token version, not banned).
     */
    @Test
    void aSessionWhoseTokensWereRevokedCanNoLongerSendOrSubscribe() throws Exception {
        BlockingQueue<StompHeaders> errorFrames = new LinkedBlockingQueue<>();
        StompSession session = connectAsync(token(ann, "ann"), errorFrames).get(10, TimeUnit.SECONDS);
        BlockingQueue<Map<String, Object>> topic = subscribe(session, "/topic/conversations/" + matched);
        send(session, matched, "before", false, "v-1");
        assertThat(topic.poll(10, TimeUnit.SECONDS)).containsEntry("clientMessageId", "v-1");

        // What a password change, reset or ban does to every session of the account (Phase 5).
        jdbc.update("UPDATE users SET token_version = token_version + 1 WHERE id = ?", ann);

        send(session, matched, "after the password change", false, "v-2");
        assertThat(errorFrames.poll(10, TimeUnit.SECONDS)).as("an ERROR frame for the revoked session").isNotNull();
        Thread.sleep(500);
        assertThat(count("messages WHERE sender_id = ? AND content = ?", ann, "after the password change")).isZero();
        assertThat(session.isConnected()).as("the server closes the revoked session").isFalse();
    }

    @Test
    void aBannedMembersOpenSessionCannotSubscribeToAnotherConversation() throws Exception {
        BlockingQueue<StompHeaders> errorFrames = new LinkedBlockingQueue<>();
        StompSession session = connectAsync(token(ann, "ann"), errorFrames).get(10, TimeUnit.SECONDS);
        jdbc.update("UPDATE users SET banned = b'1', token_version = token_version + 1 WHERE id = ?", ann);

        session.subscribe("/topic/conversations/" + readOnly, new Frames(new LinkedBlockingQueue<>()));

        assertThat(errorFrames.poll(10, TimeUnit.SECONDS)).as("the SUBSCRIBE is refused").isNotNull();
    }

    // ---------------------------------------------------------------- helpers

    private StompSession connect(String token) throws Exception {
        return connectAsync(token, new LinkedBlockingQueue<>()).get(10, TimeUnit.SECONDS);
    }

    /** Collects the headers of every STOMP ERROR frame the server sends on this connection. */
    private CompletableFuture<StompSession> connectAsync(String token, BlockingQueue<StompHeaders> errorFrames){
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + token);
        return client.connectAsync("ws://localhost:" + port + "/chat/websocket", new WebSocketHttpHeaders(), connectHeaders,
            new StompSessionHandlerAdapter() {
                @Override
                public void handleFrame(StompHeaders headers, Object payload){
                    errorFrames.add(headers);
                }

                @Override
                public Type getPayloadType(StompHeaders headers){
                    return byte[].class;
                }
            });
    }

    private BlockingQueue<Map<String, Object>> subscribe(StompSession session, String destination) throws InterruptedException {
        BlockingQueue<Map<String, Object>> queue = new LinkedBlockingQueue<>();
        session.subscribe(destination, new Frames(queue));
        Thread.sleep(300); // the SUBSCRIBE reaches the broker before anything is sent
        return queue;
    }

    private static void send(StompSession session, long conversationId, String content, boolean isImage, String clientMessageId){
        session.send("/app/sendMessage", Map.of("conversationId", conversationId, "content", content, "isImage", isImage,
            "clientMessageId", clientMessageId));
    }

    private record Frames(BlockingQueue<Map<String, Object>> queue) implements StompFrameHandler {
        @Override
        public Type getPayloadType(StompHeaders headers){
            return Map.class;
        }

        @Override
        @SuppressWarnings("unchecked")
        public void handleFrame(StompHeaders headers, Object payload){
            queue.add((Map<String, Object>) payload);
        }
    }

    private String token(long id, String who){
        return jwtUtil.generateJwtToken(new CustomUserDetails(id, email(who), "x", Role.USER, false, 0));
    }

    private String email(String who){
        return "f8ws-" + who + "-" + suffix + "@example.test";
    }

    private long insertUser(String who){
        return insert("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, confirmed, "
                + "personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            PREFIX + who + "_" + suffix, email(who), who);
    }

    private long conversation(long a, long b, boolean isMatched){
        if (isMatched){
            jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", a, b, b, a);
            jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(a, b), Math.max(a, b));
        }
        return insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')",
            Math.min(a, b), Math.max(a, b));
    }

    private long insert(String sql, Object... args){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for(int i = 0; i < args.length; i++){
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    private long count(String fromWhere, Object... args){
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + fromWhere, Long.class, args);
        return n == null ? 0 : n;
    }
}
