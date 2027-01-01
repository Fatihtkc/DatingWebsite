package com.datingapp.backend.service;

import com.datingapp.backend.dto.message.ConversationSummaryDTO;
import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.BadRequestException;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.exception.MessagingRefusedException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * V15: editing and deleting one's own chat messages, against MySQL with real commits. Who may change what, the
 * soft delete (text and photo reference gone, the row keeps its place, the history and the conversation list show
 * it as deleted after a reload), the notification that quoted the message, the photo file through the outbox with
 * a reported photo's evidence kept, the frames on the conversation topic after commit (never on rollback), and
 * concurrent edits and deletes of one message. STOMP and file storage are mocks.
 */
@MySqlIntegrationTest
class MessageEditDeleteIT {

    private static final String PREFIX = "v15_";

    @Autowired private MessageService messageService;
    @Autowired private ConversationService conversationService;
    @Autowired private ComplaintService complaintService;
    @Autowired private MediaAccessService mediaAccessService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    @MockitoBean private PushNotificationService pushService;
    @MockitoBean private SimpMessagingTemplate messagingTemplate;
    @MockitoBean private FileStorageService fileStorage;

    private String suffix;
    private long ann;
    private long bob;
    private long conversation;
    private final List<String> files = new ArrayList<>();

    @BeforeEach
    void createMembers(){
        removeTestData();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ann = insertUser("Ann");
        bob = insertUser("Bob");
        conversation = matchedConversation(ann, bob);
    }

    @AfterEach
    void removeTestData(){
        for (String file : files){
            jdbc.update("DELETE FROM file_deletions WHERE file_url = ?", file);
        }
        files.clear();
        jdbc.update("DELETE FROM complaint_images WHERE complaint_id IN (SELECT id FROM complaints WHERE complainant_id IN (SELECT id FROM users WHERE username LIKE 'v15\\_%'))");
        jdbc.update("DELETE FROM complaints WHERE complainant_id IN (SELECT id FROM users WHERE username LIKE 'v15\\_%')");
        jdbc.update("DELETE FROM users WHERE username LIKE 'v15\\_%'");
    }

    // ---------------------------------------------------------------- edit

    @Test
    void theSenderEditsTheTextTheNotificationFollowsAndTheOtherMemberIsToldAfterCommit(){
        GetMessageDTO sent = send(ann, "Coffee on Friday?");
        clearInvocations(messagingTemplate);

        GetMessageDTO edited = messageService.editMessage(member(ann), sent.getId(), "Coffee on Saturday?");

        assertThat(edited.getContent()).isEqualTo("Coffee on Saturday?");
        assertThat(edited.getEditedAt()).isNotNull();
        assertThat(edited.isDeleted()).isFalse();
        assertThat(jdbc.queryForObject("SELECT body FROM notifications WHERE type = 'NEW_MESSAGE' AND related_entity_id = ?", String.class, sent.getId()))
            .as("the notification quoted the old text").isEqualTo("Coffee on Saturday?");
        verify(messagingTemplate).convertAndSend(eq("/topic/conversations/" + conversation), (Object) argThat(frame ->
            frame instanceof Map<?, ?> map && "MESSAGE_UPDATED".equals(map.get("type"))
                && map.get("message") instanceof GetMessageDTO dto && dto.getId().equals(sent.getId()) && dto.getEditedAt() != null));

        GetMessageDTO reloaded = history(bob).get(0);
        assertThat(reloaded.getContent()).as("kept after a reload").isEqualTo("Coffee on Saturday?");
        assertThat(reloaded.getEditedAt()).isNotNull();
    }

    @Test
    void theSameTextChangesNothing(){
        GetMessageDTO sent = send(ann, "Hello");
        clearInvocations(messagingTemplate);

        GetMessageDTO same = messageService.editMessage(member(ann), sent.getId(), "Hello");

        assertThat(same.getEditedAt()).isNull();
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    void onlyTheSenderMayEditAndOnlyAWritableTextMessage(){
        GetMessageDTO fromAnn = send(ann, "Mine");
        long cara = insertUser("Cara");

        assertThatThrownBy(() -> messageService.editMessage(member(bob), fromAnn.getId(), "Bob's words"))
            .as("someone else's message").isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> messageService.editMessage(member(cara), fromAnn.getId(), "Cara's words"))
            .as("a stranger to the conversation").isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> messageService.editMessage(member(ann), 987_654_321L, "nothing"))
            .isInstanceOf(ResourceNotFoundException.class);

        long photo = photoMessage(conversation, ann, upload());
        assertThatThrownBy(() -> messageService.editMessage(member(ann), photo, "text")).isInstanceOf(BadRequestException.class);

        messageService.deleteMessage(member(ann), fromAnn.getId());
        assertThatThrownBy(() -> messageService.editMessage(member(ann), fromAnn.getId(), "back")).isInstanceOf(ConflictException.class);

        GetMessageDTO second = send(ann, "Another");
        jdbc.update("DELETE FROM matches WHERE user1_id = ? AND user2_id = ?", Math.min(ann, bob), Math.max(ann, bob));
        assertThatThrownBy(() -> messageService.editMessage(member(ann), second.getId(), "after the unmatch"))
            .as("read-only conversation").isInstanceOf(MessagingRefusedException.class);

        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", bob, ann);
        assertThatThrownBy(() -> messageService.editMessage(member(ann), second.getId(), "across a block"))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThat(contentOf(second.getId())).isEqualTo("Another");
    }

    // ---------------------------------------------------------------- delete

    @Test
    void aDeletedMessageKeepsItsPlaceButNothingOfWhatItSaidAlsoAfterAReload(){
        GetMessageDTO first = send(ann, "first");
        GetMessageDTO secret = send(ann, "a secret");
        clearInvocations(messagingTemplate);

        messageService.deleteMessage(member(ann), secret.getId());

        assertThat(contentOf(secret.getId())).as("the text is gone from the database").isEmpty();
        List<GetMessageDTO> history = history(bob);
        assertThat(history).extracting(GetMessageDTO::getId).containsExactly(secret.getId(), first.getId());
        assertThat(history.get(0).isDeleted()).isTrue();
        assertThat(history.get(0).getContent()).isEmpty();
        assertThat(history.get(0).getIsImage()).isFalse();

        ConversationSummaryDTO summary = conversationService.listConversations(bob, PageRequest.of(0, 20)).getContent().get(0);
        assertThat(summary.getLastMessage().isDeleted()).isTrue();
        assertThat(summary.getLastMessage().getPreview()).isEmpty();
        assertThat(summary.getUnreadCount()).as("a deleted message is not waiting to be read").isOne();
        assertThat(conversationService.countUnreadMessages(bob)).isOne();

        assertThat(jdbc.queryForObject("SELECT body FROM notifications WHERE type = 'NEW_MESSAGE' AND related_entity_id = ?", String.class, secret.getId()))
            .isEqualTo("This message was deleted.");
        verify(messagingTemplate).convertAndSend(eq("/topic/conversations/" + conversation), (Object) argThat(frame ->
            frame instanceof Map<?, ?> map && "MESSAGE_DELETED".equals(map.get("type")) && secret.getId().equals(map.get("messageId"))
                && map.get("message") instanceof GetMessageDTO dto && dto.isDeleted() && dto.getContent().isEmpty()));
    }

    @Test
    void onlyTheSenderMayDeleteAndDeletingAgainChangesNothing(){
        GetMessageDTO fromAnn = send(ann, "Mine");
        long cara = insertUser("Cara");

        assertThatThrownBy(() -> messageService.deleteMessage(member(bob), fromAnn.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> messageService.deleteMessage(member(cara), fromAnn.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThat(contentOf(fromAnn.getId())).isEqualTo("Mine");

        // Allowed in a read-only conversation (after an unmatch).
        jdbc.update("DELETE FROM matches WHERE user1_id = ? AND user2_id = ?", Math.min(ann, bob), Math.max(ann, bob));
        messageService.deleteMessage(member(ann), fromAnn.getId());
        clearInvocations(messagingTemplate);
        messageService.deleteMessage(member(ann), fromAnn.getId());
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    void aDeletedPhotoIsNoLongerServedItsFileGoesThroughTheOutboxAndAReportKeepsItsEvidence(){
        String photo = upload();
        String evidence = upload();
        long message = photoMessage(conversation, ann, photo);
        assertThat(mediaAccessService.accessTo(photo.substring("/uploads/".length()), member(bob)))
            .as("served before the delete").isEqualTo(MediaAccessService.Access.PRIVATE);
        when(fileStorage.copyAsEvidence(photo)).thenReturn(new FileUploadResult(evidence, null));
        complaintService.reportChatPhoto(bob, conversation, message, "not ok");

        messageService.deleteMessage(member(ann), message);

        assertThat(jdbc.queryForObject("SELECT image_url FROM messages WHERE id = ?", String.class, message)).isNull();
        // The outbox tries the file at once after commit (its row is then gone); the evidence copy is never touched.
        verify(fileStorage, timeout(5000)).removeFile(photo);
        verify(fileStorage, never()).removeFile(evidence);
        assertThat(count("complaint_images ci JOIN complaints c ON c.id = ci.complaint_id WHERE c.message_id = ? AND ci.image_url = ?", message, evidence))
            .as("the complaint still has its evidence").isOne();
        assertThat(mediaAccessService.accessTo(photo.substring("/uploads/".length()), member(bob)))
            .as("nobody gets the photo any more").isEqualTo(MediaAccessService.Access.DENIED);
        assertThat(mediaAccessService.accessTo(photo.substring("/uploads/".length()), member(ann))).isEqualTo(MediaAccessService.Access.DENIED);
        assertThatThrownBy(() -> complaintService.reportChatPhoto(bob, conversation, message, "again"))
            .as("a deleted photo can no longer be reported").isInstanceOfAny(ResourceNotFoundException.class, org.springframework.dao.DataIntegrityViolationException.class, ConflictException.class);
    }

    @Test
    void nothingChangesAndNothingIsAnnouncedWhenTheTransactionRollsBack(){
        GetMessageDTO sent = send(ann, "keep me");
        clearInvocations(messagingTemplate);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            messageService.deleteMessage(member(ann), sent.getId());
            status.setRollbackOnly();
        });

        assertThat(contentOf(sent.getId())).isEqualTo("keep me");
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    void concurrentEditsAndDeletesOfOneMessageNeverLeaveDeletedText() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try{
            for (int round = 0; round < 5; round++){
                GetMessageDTO sent = send(ann, "round " + round);
                CountDownLatch start = new CountDownLatch(1);
                Future<?> edit = pool.submit(() -> {
                    start.await();
                    try{
                        messageService.editMessage(member(ann), sent.getId(), "edited " + UUID.randomUUID());
                    } catch (ConflictException deletedFirst){
                        // the delete won: allowed
                    }
                    return null;
                });
                Future<?> delete = pool.submit(() -> {
                    start.await();
                    messageService.deleteMessage(member(ann), sent.getId());
                    return null;
                });
                start.countDown();
                edit.get(30, TimeUnit.SECONDS);
                delete.get(30, TimeUnit.SECONDS);

                assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM messages WHERE id = ?", Boolean.class, sent.getId())).isTrue();
                assertThat(contentOf(sent.getId())).as("round %d: a deleted message keeps no text", round).isEmpty();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------------------------------------------------------------- notification text length (found on the way)

    @Test
    void aLongMessageIsSentAndItsNotificationFitsItsColumn(){
        String text = "\uD83D\uDE00".repeat(10) + "x".repeat(1990);

        GetMessageDTO sent = send(ann, text);

        assertThat(contentOf(sent.getId())).isEqualTo(text);
        String body = jdbc.queryForObject("SELECT body FROM notifications WHERE type = 'NEW_MESSAGE' AND related_entity_id = ?", String.class, sent.getId());
        assertThat(body.codePointCount(0, body.length())).isEqualTo(NotificationTexts.MAX_LENGTH);
        assertThat(body).startsWith("\uD83D\uDE00").endsWith("\u2026");
    }

    // ---------------------------------------------------------------- helpers

    private String upload(){
        String url = "/uploads/" + UUID.randomUUID() + ".jpg";
        files.add(url);
        return url;
    }

    private GetMessageDTO send(long sender, String content){
        return messageService.saveMessage(member(sender), new SendMessageDTO(conversation, content, false, null));
    }

    private List<GetMessageDTO> history(long reader){
        return new ArrayList<>(messageService.getChatMessages(member(reader), conversation, PageRequest.of(0, 50)).getContent());
    }

    private CustomUserDetails member(long id){
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id);
        return new CustomUserDetails(id, email, "x", Role.USER, false);
    }

    private String contentOf(long messageId){
        return jdbc.queryForObject("SELECT content FROM messages WHERE id = ?", String.class, messageId);
    }

    private long count(String fromWhere, Object... args){
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + fromWhere, Long.class, args);
        return n == null ? 0 : n;
    }

    private long insertUser(String firstName){
        String username = PREFIX + firstName.toLowerCase() + "_" + suffix;
        return insert("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, confirmed, "
                + "personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            username, username.replace('_', '-') + "@example.test", firstName);
    }

    private long matchedConversation(long a, long b){
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", a, b, b, a);
        jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(a, b), Math.max(a, b));
        return insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')",
            Math.min(a, b), Math.max(a, b));
    }

    private long photoMessage(long conversationId, long senderId, String url){
        return insert("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read, image_url) VALUES (?, ?, ?, NOW(6), b'1', b'0', ?)",
            conversationId, senderId, url, url);
    }

    private long insert(String sql, Object... args){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++){
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }
}
