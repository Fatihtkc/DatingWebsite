package com.datingapp.backend.service;

import com.datingapp.backend.dto.message.ConversationSummaryDTO;
import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.ContentPolicyViolationException;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.exception.MessagingRefusedException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F8 (chat) against MySQL with real commits: the conversation list (visibility, order, preview, unread counts,
 * matched flag), read state with its read receipt after commit, photo messages (every rule checked before a file
 * is stored; only approved photos; files deleted with the conversation through the outbox) and who may load a
 * chat photo. File storage and STOMP are mocks. Not @Transactional; the users (and through the V2 cascades
 * everything that hangs off them) are removed afterwards.
 */
@MySqlIntegrationTest
class ChatIT {

    private static final String PREFIX = "f8_";

    @Autowired private ConversationService conversationService;
    @Autowired private MessageService messageService;
    @Autowired private UserBlockService blockService;
    @Autowired private AccountDeletionService accountDeletionService;
    @Autowired private MediaAccessService mediaAccessService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    @MockitoBean private PushNotificationService pushService;
    @MockitoBean private SimpMessagingTemplate messagingTemplate;
    @MockitoBean private FileStorageService fileStorage;

    private String suffix;
    private long ann;
    private long bob;

    @BeforeEach
    void createMembers(){
        removeTestData();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ann = insertUser("Ann", true, false);
        bob = insertUser("Bob", true, false);
    }

    @AfterEach
    void removeTestData(){
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/f8%'");
        // Deleted accounts are tombstones with another username: remove them by id too.
        jdbc.update("DELETE FROM users WHERE username LIKE 'f8\\_%' OR id IN (?, ?)", ann, bob);
    }

    // ---------------------------------------------------------------- list and unread counts

    @Test
    void theListShowsReachableConversationsNewestFirstWithPreviewUnreadCountAndMatchState(){
        long cara = insertUser("Cara", true, false);
        long dan = insertUser("Dan", true, true);    // banned
        long eve = insertUser("Eve", true, false);   // blocked by Ann below
        long withBob = conversation(ann, bob, true);
        long withCara = conversation(ann, cara, false); // unmatched: read-only
        long withDan = conversation(ann, dan, true);
        long withEve = conversation(ann, eve, true);
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", ann, eve);

        message(withCara, cara, "older message", "2026-01-01 10:00:00");
        message(withBob, bob, "first from Bob", "2026-01-02 10:00:00");
        message(withBob, ann, "Ann answers", "2026-01-02 10:01:00");
        message(withBob, bob, "x".repeat(300), "2026-01-02 10:02:00");
        message(withDan, dan, "hidden", "2026-01-03 10:00:00");
        message(withEve, eve, "hidden too", "2026-01-03 10:00:00");

        Page<ConversationSummaryDTO> page = conversationService.listConversations(ann, PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).as("banned and blocked are left out").isEqualTo(2);
        assertThat(page.getContent()).extracting(ConversationSummaryDTO::getId).containsExactly(withBob, withCara);

        ConversationSummaryDTO first = page.getContent().get(0);
        assertThat(first.getOtherUser().getId()).isEqualTo(bob);
        assertThat(first.getOtherUser().getAge()).isNotNull();
        assertThat(first.getUnreadCount()).as("Bob's two messages; Ann's own does not count").isEqualTo(2);
        assertThat(first.isMatched()).isTrue();
        assertThat(first.getLastMessage().getSenderId()).isEqualTo(bob);
        assertThat(first.getLastMessage().getPreview()).hasSize(ConversationSummaryDTO.PREVIEW_LENGTH);

        ConversationSummaryDTO second = page.getContent().get(1);
        assertThat(second.isMatched()).as("unmatched: read-only, still listed").isFalse();
        assertThat(second.getUnreadCount()).isEqualTo(1);

        assertThat(conversationService.countUnreadMessages(ann)).as("same set as the list").isEqualTo(3);
        assertThat(conversationService.countUnreadMessages(bob)).as("Ann's one message").isEqualTo(1);
    }

    @Test
    void aConversationWithoutMessagesIsListedWithoutAPreview(){
        long id = conversation(ann, bob, true);

        ConversationSummaryDTO only = conversationService.listConversations(ann, PageRequest.of(0, 20)).getContent().get(0);

        assertThat(only.getId()).isEqualTo(id);
        assertThat(only.getLastMessage()).isNull();
        assertThat(only.getUnreadCount()).isZero();
    }

    // ---------------------------------------------------------------- read state

    @Test
    void markingAsReadReadsOnlyTheOtherMembersMessagesAndAnnouncesItAfterCommit(){
        long id = conversation(ann, bob, true);
        message(id, bob, "one", "2026-01-02 10:00:00");
        long last = message(id, bob, "two", "2026-01-02 10:01:00");
        message(id, ann, "mine", "2026-01-02 10:02:00");
        jdbc.update("UPDATE conversations SET user1has_unread = b'1', user2has_unread = b'1' WHERE id = ?", id);

        conversationService.markRead(id, ann);

        assertThat(count("messages WHERE conversation_id = ? AND sender_id = ? AND is_read = b'1'", id, bob)).isEqualTo(2);
        assertThat(count("messages WHERE conversation_id = ? AND sender_id = ? AND is_read = b'0'", id, ann)).as("Bob has not read it").isOne();
        assertThat(annHasUnread(id)).isFalse();
        assertThat(conversationService.countUnreadMessages(ann)).isZero();
        verify(messagingTemplate).convertAndSend("/topic/conversations/" + id,
            (Object) Map.of("type", "READ", "conversationId", id, "readerId", ann, "lastReadMessageId", last));
    }

    @Test
    void nothingIsAnnouncedWhenNothingWasUnreadOrTheTransactionRollsBack(){
        long id = conversation(ann, bob, true);
        message(id, bob, "one", "2026-01-02 10:00:00");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            conversationService.markRead(id, ann);
            status.setRollbackOnly();
        });
        assertThat(count("messages WHERE conversation_id = ? AND is_read = b'0'", id)).isOne();

        conversationService.markRead(id, bob); // Bob has nothing unread here

        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    void onlyMembersCanMarkAConversationAsReadAndNeverAcrossABlock(){
        long cara = insertUser("Cara", true, false);
        long id = conversation(ann, bob, true);
        message(id, bob, "one", "2026-01-02 10:00:00");

        assertThatThrownBy(() -> conversationService.markRead(id, cara)).isInstanceOf(ResourceNotFoundException.class);
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", bob, ann);
        assertThatThrownBy(() -> conversationService.markRead(id, ann)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(count("messages WHERE conversation_id = ? AND is_read = b'0'", id)).isOne();
    }

    @Test
    void aNewMessageMarksTheConversationUnreadForTheReceiverAndEchoesTheClientId(){
        long id = conversation(ann, bob, true);

        SendMessageDTO dto = new SendMessageDTO(id, "hello", false, "client-1");
        GetMessageDTO saved = messageService.saveMessage(principal(ann), dto);

        assertThat(saved.getClientMessageId()).isEqualTo("client-1");
        assertThat(bobHasUnread(id)).isTrue();
        assertThat(annHasUnread(id)).isFalse();
        assertThat(messageService.getChatMessages(principal(bob), id, PageRequest.of(0, 20)).getContent().get(0).getClientMessageId())
            .as("never stored").isNull();
    }

    @Test
    void aTypedPhotoIsRefused(){
        long id = conversation(ann, bob, true);

        assertThatThrownBy(() -> messageService.saveMessage(principal(ann), new SendMessageDTO(id, "/uploads/x.jpg", true, null)))
            .isInstanceOf(FieldValidationException.class);
        assertThat(count("messages WHERE conversation_id = ?", id)).isZero();
    }

    // ---------------------------------------------------------------- photos

    @Test
    void aPhotoIsStoredAsAPhotoMessageAndNotifiesTheReceiver(){
        long id = conversation(ann, bob, true);
        String url = "/uploads/f8" + UUID.randomUUID().toString().substring(2) + ".jpg";
        when(fileStorage.storeMessageImage(any())).thenReturn(new FileUploadResult(url, ModerationStatus.APPROVED));

        GetMessageDTO saved = messageService.sendPhoto(principal(ann), id, photo());

        assertThat(saved.getIsImage()).isTrue();
        assertThat(saved.getContent()).isEqualTo(url);
        assertThat(jdbc.queryForObject("SELECT image_url FROM messages WHERE id = ?", String.class, saved.getId())).isEqualTo(url);
        assertThat(count("notifications WHERE recipient_id = ? AND type = 'NEW_MESSAGE' AND body = 'Sent a photo'", bob)).isOne();
        assertThat(conversationService.listConversations(bob, PageRequest.of(0, 20)).getContent().get(0).getLastMessage())
            .satisfies(last -> {
                assertThat(last.getIsImage()).isTrue();
                assertThat(last.getPreview()).as("no URL in the preview").isEmpty();
            });
    }

    @Test
    void everyRuleIsCheckedBeforeAPhotoIsStored(){
        long cara = insertUser("Cara", true, false);
        long unmatched = conversation(ann, cara, false);
        long matched = conversation(ann, bob, true);

        assertThatThrownBy(() -> messageService.sendPhoto(principal(ann), unmatched, photo()))
            .isInstanceOf(MessagingRefusedException.class);
        assertThatThrownBy(() -> messageService.sendPhoto(principal(cara), matched, photo()))
            .as("not a member").isInstanceOf(ResourceNotFoundException.class);
        jdbc.update("UPDATE users SET banned = b'1' WHERE id = ?", bob);
        assertThatThrownBy(() -> messageService.sendPhoto(principal(ann), matched, photo()))
            .isInstanceOf(MessagingRefusedException.class)
            .extracting(e -> ((MessagingRefusedException) e).getReason()).isEqualTo(MessagingRefusedException.Reason.RECIPIENT_UNAVAILABLE);

        verify(fileStorage, never()).storeMessageImage(any());
    }

    @Test
    void aPhotoThatFailsTheCheckSavesNoMessage(){
        long id = conversation(ann, bob, true);
        when(fileStorage.storeMessageImage(any())).thenThrow(new ContentPolicyViolationException("no"));

        assertThatThrownBy(() -> messageService.sendPhoto(principal(ann), id, photo())).isInstanceOf(ContentPolicyViolationException.class);

        assertThat(count("messages WHERE conversation_id = ?", id)).isZero();
        assertThat(count("notifications WHERE recipient_id = ?", bob)).isZero();
    }

    @Test
    void aChatPhotoIsForTheTwoMembersOnlyAndNotAcrossABlock(){
        long cara = insertUser("Cara", true, false);
        long id = conversation(ann, bob, true);
        String file = UUID.randomUUID() + ".jpg";
        photoMessage(id, bob, "/uploads/" + file);

        assertThat(mediaAccessService.accessTo(file, principal(ann))).isEqualTo(MediaAccessService.Access.PRIVATE);
        assertThat(mediaAccessService.accessTo(file, principal(bob))).isEqualTo(MediaAccessService.Access.PRIVATE);
        assertThat(mediaAccessService.accessTo(file, principal(cara))).isEqualTo(MediaAccessService.Access.DENIED);
        assertThat(mediaAccessService.accessTo(file, null)).isEqualTo(MediaAccessService.Access.DENIED);
        assertThat(mediaAccessService.accessTo(file, new CustomUserDetails(ann, "x@example.test", "x", Role.MODERATOR, false)))
            .as("staff with the same numeric id").isEqualTo(MediaAccessService.Access.DENIED);

        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", bob, ann);
        assertThat(mediaAccessService.accessTo(file, principal(ann))).isEqualTo(MediaAccessService.Access.DENIED);
    }

    @Test
    void blockingHandsTheConversationsPhotosToTheDeletionOutbox(){
        long id = conversation(ann, bob, true);
        String url = "/uploads/f8" + UUID.randomUUID().toString().substring(2) + ".jpg";
        photoMessage(id, bob, url);

        blockService.blockUser(ann, bob);

        assertThat(count("conversations WHERE id = ?", id)).isZero();
        verify(fileStorage, org.mockito.Mockito.timeout(5000)).removeFile(url);
    }

    @Test
    void deletingAnAccountHandsItsConversationsPhotosToTheDeletionOutbox(){
        org.springframework.security.crypto.password.PasswordEncoder encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
        jdbc.update("UPDATE users SET password = ? WHERE id = ?", encoder.encode("DeleteMe12345"), ann);
        long id = conversation(ann, bob, true);
        String url = "/uploads/f8" + UUID.randomUUID().toString().substring(2) + ".png";
        photoMessage(id, ann, url);

        accountDeletionService.deleteAccount(ann, "DeleteMe12345");

        assertThat(count("conversations WHERE id = ?", id)).isZero();
        verify(fileStorage, org.mockito.Mockito.timeout(5000)).removeFile(url);
    }

    // ---------------------------------------------------------------- helpers (columns from the migrations)

    private long insertUser(String firstName, boolean approved, boolean banned){
        String username = PREFIX + firstName.toLowerCase() + "_" + suffix;
        return insert("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, confirmed, "
                + "personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', ?, ?, b'0', 0, 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            username, username.replace('_', '-') + "@example.test", firstName, approved, banned);
    }

    private long conversation(long a, long b, boolean matched){
        if (matched){
            jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", a, b, b, a);
            jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(a, b), Math.max(a, b));
        }
        return insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')",
            Math.min(a, b), Math.max(a, b));
    }

    private long message(long conversationId, long senderId, String content, String sentAt){
        long id = insert("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES (?, ?, ?, ?, b'0', b'0')",
            conversationId, senderId, content, sentAt);
        jdbc.update("UPDATE conversations SET last_message_at = ? WHERE id = ?", sentAt, conversationId);
        return id;
    }

    private void photoMessage(long conversationId, long senderId, String url){
        insert("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read, image_url) VALUES (?, ?, ?, NOW(6), b'1', b'0', ?)",
            conversationId, senderId, url, url);
    }

    private boolean annHasUnread(long conversationId){
        return hasUnread(conversationId, ann);
    }

    private boolean bobHasUnread(long conversationId){
        return hasUnread(conversationId, bob);
    }

    private boolean hasUnread(long conversationId, long member){
        String column = member == Math.min(ann, bob) ? "user1has_unread" : "user2has_unread";
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT " + column + " FROM conversations WHERE id = ?", Boolean.class, conversationId));
    }

    private static MockMultipartFile photo(){
        return new MockMultipartFile("image", "photo.jpg", "image/jpeg", new byte[]{1, 2, 3});
    }

    private static CustomUserDetails principal(long id){
        return new CustomUserDetails(id, "f8@example.test", "x", Role.USER, false);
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
