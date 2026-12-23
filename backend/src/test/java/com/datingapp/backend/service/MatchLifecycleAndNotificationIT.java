package com.datingapp.backend.service;

import com.datingapp.backend.exception.MessagingRefusedException;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * Phase 9 against MySQL with real commits.
 *
 * Notifications (root F5): match and message notifications are written in the transaction that creates the
 * match or the message, so they commit or roll back with it, and the push goes out only after the commit (it
 * used to be dropped for messages). Lifecycle (root F7): an unmatch removes both likes and leaves the
 * conversation read-only; taking back a like ends the match; a block removes the match, the likes and the
 * conversation, and a conversation left over across a block is unreachable.
 *
 * Push sending and STOMP are mocks. Not @Transactional; the users (and through the V2 cascades everything
 * that hangs off them) are removed afterwards.
 */
@MySqlIntegrationTest
class MatchLifecycleAndNotificationIT {

    private static final String PREFIX = "p9_";

    @Autowired private MatchService matchService;
    @Autowired private LikeService likeService;
    @Autowired private UserBlockService blockService;
    @Autowired private MessageService messageService;
    @Autowired private ConversationService conversationService;
    @Autowired private ConversationRepository conversationRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    @MockitoBean private PushNotificationService pushService;
    @MockitoBean private SimpMessagingTemplate messagingTemplate;

    private long ann;
    private long bob;

    @BeforeEach
    void createMembers(){
        removeTestData();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        ann = insertUser("Ann", suffix);
        bob = insertUser("Bob", suffix);
        settings(ann, "token-ann");
        settings(bob, "token-bob");
    }

    @AfterEach
    void removeTestData(){
        jdbc.update("DELETE FROM users WHERE username LIKE 'p9\\_%'");
    }

    // ---------------------------------------------------------------- notifications

    @Test
    void matchNotificationsCommitWithTheMatchAndArePushedAfterwards(){
        mutualLikes();

        matchService.createMatch(ann, bob);

        assertThat(count("notifications WHERE type = 'NEW_MATCH' AND recipient_id IN (?, ?)", ann, bob)).isEqualTo(2);
        verify(pushService, timeout(5000)).send(eq(ann), eq("token-ann"), anyString(), anyString(), anyString());
        verify(pushService, timeout(5000)).send(eq(bob), eq("token-bob"), anyString(), anyString(), anyString());
    }

    @Test
    void aRolledBackMatchLeavesNoNotificationAndPushesNothing(){
        mutualLikes();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            matchService.createMatch(ann, bob);
            status.setRollbackOnly();
        });

        assertThat(count("matches WHERE user1_id = ? AND user2_id = ?", Math.min(ann, bob), Math.max(ann, bob))).isZero();
        assertThat(count("notifications WHERE recipient_id IN (?, ?)", ann, bob)).isZero();
        verify(pushService, after(1500).never()).send(anyLong(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void aMessageNotificationCommitsWithTheMessageAndIsPushedToAnOfflineReceiver(){
        long conversation = matchedWithConversation();

        messageService.saveMessage(principal(ann), message(conversation, "hello"));

        assertThat(count("notifications WHERE type = 'NEW_MESSAGE' AND recipient_id = ?", bob)).isOne();
        verify(pushService, timeout(5000)).send(eq(bob), eq("token-bob"), anyString(), eq("hello"), anyString());
    }

    @Test
    void aRolledBackMessageLeavesNoNotificationAndPushesNothing(){
        long conversation = matchedWithConversation();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            messageService.saveMessage(principal(ann), message(conversation, "never sent"));
            status.setRollbackOnly();
        });

        assertThat(count("messages WHERE conversation_id = ?", conversation)).isZero();
        assertThat(count("notifications WHERE recipient_id = ?", bob)).isZero();
        verify(pushService, after(1500).never()).send(anyLong(), anyString(), anyString(), anyString(), any());
    }

    // ---------------------------------------------------------------- lifecycle

    @Test
    void anUnmatchRemovesBothLikesAndLeavesTheConversationReadOnly(){
        long conversation = matchedWithConversation();
        jdbc.update("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES (?, ?, 'old', NOW(6), b'0', b'0')",
            conversation, bob);
        long matchId = jdbc.queryForObject("SELECT id FROM matches WHERE user1_id = ? AND user2_id = ?", Long.class,
            Math.min(ann, bob), Math.max(ann, bob));

        matchService.deleteMatch(matchId, ann);

        assertThat(count("user_likes WHERE liker_id IN (?, ?) AND liked_id IN (?, ?)", ann, bob, ann, bob)).isZero();
        assertThatThrownBy(() -> matchService.createMatch(bob, ann)).as("the old match cannot come back").isInstanceOf(ConflictException.class);

        // Read-only: both can still open and read it...
        assertThat(conversationService.getOrCreateConversation(bob, ann).getId()).isEqualTo(conversation);
        assertThat(messageService.getChatMessages(principal(bob), conversation, PageRequest.of(0, 20)).getTotalElements()).isOne();
        assertThat(conversationRepository.existsAccessibleByIdAndUserId(conversation, ann)).as("may still subscribe").isTrue();
        // ...but nobody can write to it (the STOMP SEND handler calls this same method).
        assertThatThrownBy(() -> messageService.saveMessage(principal(ann), message(conversation, "still there?")))
            .isInstanceOf(MessagingRefusedException.class)
            .extracting(e -> ((MessagingRefusedException) e).getReason()).isEqualTo(MessagingRefusedException.Reason.NOT_MATCHED);
        assertThat(count("messages WHERE conversation_id = ?", conversation)).isOne();
    }

    @Test
    void withoutAMatchNoNewConversationIsCreated(){
        assertThatThrownBy(() -> conversationService.getOrCreateConversation(ann, bob)).isInstanceOf(IllegalArgumentException.class);
        assertThat(count("conversations WHERE user1_id = ? AND user2_id = ?", Math.min(ann, bob), Math.max(ann, bob))).isZero();
    }

    @Test
    void takingBackALikeEndsTheMatch(){
        matchedWithConversation();
        long annLike = jdbc.queryForObject("SELECT id FROM user_likes WHERE liker_id = ? AND liked_id = ?", Long.class, ann, bob);

        likeService.removeLike(annLike, ann);

        assertThat(count("matches WHERE user1_id = ? AND user2_id = ?", Math.min(ann, bob), Math.max(ann, bob))).isZero();
        assertThat(count("user_likes WHERE liker_id = ? AND liked_id = ?", bob, ann)).as("the other like stays").isOne();
        assertThatThrownBy(() -> matchService.createMatch(bob, ann)).isInstanceOf(ConflictException.class);
    }

    @Test
    void aBlockRemovesTheMatchTheLikesAndTheConversationAndTellsTheOpenChatAfterCommit(){
        long conversation = matchedWithConversation();
        jdbc.update("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES (?, ?, 'gone', NOW(6), b'0', b'0')",
            conversation, bob);

        blockService.blockUser(ann, bob);

        assertThat(count("matches WHERE user1_id = ? AND user2_id = ?", Math.min(ann, bob), Math.max(ann, bob))).isZero();
        assertThat(count("user_likes WHERE liker_id IN (?, ?) AND liked_id IN (?, ?)", ann, bob, ann, bob)).isZero();
        assertThat(count("conversations WHERE id = ?", conversation)).isZero();
        assertThat(count("messages WHERE conversation_id = ?", conversation)).isZero();
        verify(messagingTemplate).convertAndSend("/topic/conversations/" + conversation,
            (Object) Map.of("type", "CONVERSATION_DELETED", "conversationId", conversation));

        assertThatThrownBy(() -> conversationService.getOrCreateConversation(bob, ann)).isInstanceOf(IllegalArgumentException.class);

        // Unblocking brings nothing back.
        blockService.unblockUser(ann, bob);
        assertThatThrownBy(() -> matchService.createMatch(bob, ann)).isInstanceOf(ConflictException.class);
    }

    @Test
    void aRolledBackBlockKeepsEverythingAndAnnouncesNothing(){
        long conversation = matchedWithConversation();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            blockService.blockUser(ann, bob);
            status.setRollbackOnly();
        });

        assertThat(count("conversations WHERE id = ?", conversation)).isOne();
        assertThat(count("user_likes WHERE liker_id IN (?, ?) AND liked_id IN (?, ?)", ann, bob, ann, bob)).isEqualTo(2);
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    void aConversationLeftOverAcrossABlockCannotBeReachedAtAll(){
        // As a block made before Phase 9 left it: conversation and messages still there.
        long conversation = insertConversation();
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", bob, ann);

        assertThatThrownBy(() -> messageService.getChatMessages(principal(ann), conversation, PageRequest.of(0, 20)))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> messageService.saveMessage(principal(ann), message(conversation, "hi")))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> conversationService.getOrCreateConversation(ann, bob)).isInstanceOf(IllegalArgumentException.class);
        assertThat(conversationRepository.existsAccessibleByIdAndUserId(conversation, ann)).as("SUBSCRIBE refused").isFalse();
        assertThat(conversationRepository.existsAccessibleByIdAndUserId(conversation, bob)).isFalse();
    }

    // ---------------------------------------------------------------- helpers (columns from the migrations)

    private void mutualLikes(){
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", ann, bob, bob, ann);
    }

    /** Mutual likes, a match and a conversation, as the normal flow leaves them. */
    private long matchedWithConversation(){
        mutualLikes();
        jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(ann, bob), Math.max(ann, bob));
        return insertConversation();
    }

    private long insertConversation(){
        return insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')",
            Math.min(ann, bob), Math.max(ann, bob));
    }

    private long insertUser(String firstName, String suffix){
        String username = PREFIX + firstName.toLowerCase() + "_" + suffix;
        return insert("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, confirmed, "
                + "personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            username, username.replace('_', '-') + "@example.test", firstName);
    }

    private void settings(long userId, String token){
        jdbc.update("INSERT INTO notification_settings (user_id, fcm_token, like_notifications_enabled, match_notifications_enabled, "
            + "message_notifications_enabled) VALUES (?, ?, b'1', b'1', b'1')", userId, token);
    }

    private static CustomUserDetails principal(long id){
        return new CustomUserDetails(id, "p9@example.test", "x", Role.USER, false);
    }

    private static SendMessageDTO message(long conversationId, String content){
        SendMessageDTO dto = new SendMessageDTO();
        dto.setConversationId(conversationId);
        dto.setContent(content);
        dto.setIsImage(false);
        return dto;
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
