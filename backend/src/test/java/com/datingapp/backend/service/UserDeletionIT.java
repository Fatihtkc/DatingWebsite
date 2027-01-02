package com.datingapp.backend.service;

import com.datingapp.backend.records.NearbyFilter;
import com.datingapp.backend.service.DiscoverService;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.InvalidPasswordException;
import com.datingapp.backend.listener.ConversationsDeletedListener;
import com.datingapp.backend.security.AccessTokenAuthenticator;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Account deletion by anonymisation (Phase 8) against MySQL with real commits: the users row stays as a
 * tombstone without personal data; everything that belongs to the member goes in one transaction; complaints
 * keep their account; sessions end and the e-mail is free again; the account disappears from every list;
 * photo files are deleted after commit (outbox) and never on rollback; open chats hear that their conversation
 * is gone. Not @Transactional; rows are removed afterwards.
 *
 * Storage and STOMP are mocks: nothing touches the disk or a socket.
 */
@MySqlIntegrationTest
class UserDeletionIT {

    private static final String PASSWORD = "Password12345";

    @Autowired private UserService userService;
    @Autowired private DiscoverService discoverService;
    @Autowired private AccountEmailService accountEmailService;
    @Autowired private AccessTokenAuthenticator authenticator;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ConversationService conversationService;

    @MockitoBean private FileStorageService storage;
    @MockitoBean private SimpMessagingTemplate messagingTemplate;

    private String hash;
    private long deleted;
    private long other;
    private String deletedEmail;

    @BeforeEach
    void createUsers(){
        removeTestData();
        hash = passwordEncoder.encode(PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        deletedEmail = "deleted-" + suffix + "@example.test";
        deleted = insertUser("deleted_" + suffix, deletedEmail);
        other = insertUser("other_" + suffix, "other-" + suffix + "@example.test");
        jdbc.update("INSERT INTO account_emails (email, account_type, account_id) VALUES (?, 'USER', ?)", deletedEmail, deleted);
    }

    @AfterEach
    void removeTestData(){
        for(String table : new String[]{
            "file_deletions", "account_emails", "messages", "conversations", "matches", "user_likes", "user_blocks", "notifications",
            "notification_settings", "token", "refresh_tokens", "complaint_images", "complaints",
            "user_images", "users"}){
            jdbc.update("DELETE FROM " + table);
        }
    }

    // ---------------------------------------------------------------- the tombstone

    @Test
    void theRowStaysWithoutAnyPersonalData(){
        jdbc.update("UPDATE users SET first_name = 'Ada', last_name = 'Lovelace', shorter_bio = 'bio', hobbies = 'chess', "
            + "location = 'Istanbul', favorite_music = 'jazz', weekend_plans = 'sea', height = 170, gender = 'FEMALE' WHERE id = ?", deleted);

        userService.deleteUser(deleted, PASSWORD);

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", deleted);
        assertThat(row.get("email")).isEqualTo("deleted-" + deleted + "@deleted.invalid");
        assertThat(row.get("username")).isEqualTo("deleted_" + deleted);
        for(String column : new String[]{"first_name", "last_name", "shorter_bio", "hobbies", "location", "favorite_music",
                "weekend_plans", "height", "gender", "body_type", "diet", "smoke", "alcohol", "relationship_type"}){
            assertThat(row.get(column)).as(column).isNull();
        }
        assertThat(row.get("birth_date").toString()).isEqualTo("1900-01-01");
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(((Number) row.get("token_version")).intValue()).isEqualTo(1);
        assertThat(passwordEncoder.matches(PASSWORD, (String) row.get("password"))).as("the old password is gone").isFalse();
        assertThat(jdbc.queryForObject("SELECT ST_X(location_point) = 0 AND ST_Y(location_point) = 0 FROM users WHERE id = ?", Long.class, deleted))
            .as("no place").isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT approved + 0 FROM users WHERE id = ?", Integer.class, deleted)).isZero();
    }

    @Test
    void everythingThatBelongsToTheMemberGoesAndOtherMembersKeepTheirs(){
        insertImage(deleted, "/uploads/p1.jpg");
        insertImage(other, "/uploads/kept.jpg");
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", deleted, other, other, deleted);
        jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(deleted, other), Math.max(deleted, other));
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", other, deleted);
        jdbc.update("INSERT INTO notifications (recipient_id, type, title, body, is_read, created_at) VALUES (?, 'NEW_MATCH', 't', 'b', b'0', NOW(6))", deleted);
        jdbc.update("INSERT INTO notification_settings (user_id, fcm_token, like_notifications_enabled, match_notifications_enabled, "
            + "message_notifications_enabled) VALUES (?, 'fcm', b'1', b'1', b'1')", deleted);
        jdbc.update("INSERT INTO token (hash_token, user_id, account_type, account_id, type, expiry_date) "
            + "VALUES (?, ?, 'USER', ?, 'PASSWORD_RESET', NOW(6) + INTERVAL 15 MINUTE)", "reset-" + deleted, deleted, deleted); // V11 columns
        long conversation = insertConversation(deleted, other);
        insertMessage(conversation, deleted, "from the deleted member");
        insertMessage(conversation, other, "from the other member");

        userService.deleteUser(deleted, PASSWORD);

        assertThat(count("user_images WHERE user_id = ?", deleted)).isZero();
        assertThat(count("user_images WHERE user_id = ?", other)).isOne();
        assertThat(count("user_likes WHERE liker_id = ? OR liked_id = ?", deleted, deleted)).isZero();
        assertThat(count("matches WHERE user1_id = ? OR user2_id = ?", deleted, deleted)).isZero();
        assertThat(count("user_blocks WHERE blocker_id = ? OR blocked_id = ?", deleted, deleted)).isZero();
        assertThat(count("notifications WHERE recipient_id = ?", deleted)).isZero();
        assertThat(count("notification_settings WHERE user_id = ?", deleted)).isZero();
        assertThat(count("token WHERE user_id = ?", deleted)).isZero();
        // The owner's decision: the conversation and BOTH people's messages go.
        assertThat(count("conversations WHERE id = ?", conversation)).isZero();
        assertThat(count("messages WHERE conversation_id = ?", conversation)).isZero();
        assertThat(count("users WHERE id = ?", other)).isOne();
    }

    @Test
    void complaintsAndTheirEvidenceKeepPointingAtTheAccount(){
        long byDeleted = insertComplaint(deleted, other);
        long againstDeleted = insertComplaint(other, deleted);
        jdbc.update("INSERT INTO complaint_images (complaint_id, image_url) VALUES (?, '/uploads/e1.jpg')", byDeleted);

        userService.deleteUser(deleted, PASSWORD);

        assertThat(jdbc.queryForObject("SELECT complainant_id FROM complaints WHERE id = ?", Long.class, byDeleted)).isEqualTo(deleted);
        assertThat(jdbc.queryForObject("SELECT complained_id FROM complaints WHERE id = ?", Long.class, againstDeleted)).isEqualTo(deleted);
        assertThat(count("complaint_images WHERE complaint_id = ?", byDeleted)).isOne();
        verify(storage, never()).removeFile("/uploads/e1.jpg");
    }

    // ---------------------------------------------------------------- sessions and the e-mail

    @Test
    void sessionsEndAndTheEmailIsFreeForANewAccount(){
        String accessToken = jwtUtil.generateJwtToken(new CustomUserDetails(deleted, deletedEmail, "x", Role.USER, false, 0));
        insertRefreshToken(deletedEmail, deleted, "family-a");
        assertThat(authenticator.authenticate(accessToken)).isPresent();
        assertThat(accountEmailService.isInUse(deletedEmail)).isTrue();

        userService.deleteUser(deleted, PASSWORD);

        assertThat(authenticator.authenticate(accessToken)).as("the old access token").isEmpty();
        assertThat(count("refresh_tokens WHERE account_id = ? AND revoked = b'0'", deleted)).isZero();
        assertThat(count("account_emails WHERE account_type = 'USER' AND account_id = ?", deleted)).as("released in the same transaction").isZero();
        assertThat(accountEmailService.isInUse(deletedEmail)).as("free for a new signup").isFalse();
    }

    // ---------------------------------------------------------------- confirmation and repetition

    @Test
    void aWrongPasswordChangesNothing(){
        insertImage(deleted, "/uploads/p1.jpg");

        assertThatThrownBy(() -> userService.deleteUser(deleted, "WrongPassword1")).isInstanceOf(InvalidPasswordException.class);

        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, deleted)).isEqualTo(deletedEmail);
        assertThat(count("users WHERE id = ? AND deleted_at IS NULL", deleted)).isOne();
        assertThat(count("user_images WHERE user_id = ?", deleted)).isOne();
        verifyNoInteractions(storage);
    }

    @Test
    void deletingAgainIsANoOpWithoutAPasswordCheck(){
        userService.deleteUser(deleted, PASSWORD);
        Map<String, Object> first = jdbc.queryForMap("SELECT deleted_at, token_version, password FROM users WHERE id = ?", deleted);

        // The tombstone's password is random, so checking it again could only fail; it is not checked.
        userService.deleteUser(deleted, "anything at all");

        assertThat(jdbc.queryForMap("SELECT deleted_at, token_version, password FROM users WHERE id = ?", deleted)).isEqualTo(first);
    }

    // ---------------------------------------------------------------- visibility

    @Test
    void theTombstoneAppearsInNoMemberOrStaffList(){
        userService.deleteUser(deleted, PASSWORD);
        // Even if something marked it approved again, deleted_at alone keeps it out.
        jdbc.update("UPDATE users SET approved = b'1' WHERE id = ?", deleted);

        assertThat(userService.getVisibleProfiles(other, PageRequest.of(0, 50)).getContent())
            .noneMatch(profile -> profile.getId().equals(deleted));
        assertThat(discoverService.recommend(other, 100, NearbyFilter.NONE, 50))
            .as("POINT(0 0) is never a neighbour").noneMatch(user -> user.getId().equals(deleted));
        assertThat(userService.getAllUsers(PageRequest.of(0, 50)).getContent())
            .as("staff list").noneMatch(profile -> profile.getId().equals(deleted));
        assertThatThrownBy(() -> userService.getUserById(deleted, other)).isInstanceOf(com.datingapp.backend.exception.UserNotFoundException.class);
        assertThat(userService.getUserById(deleted).isDeleted()).as("staff opening it see a tombstone").isTrue();
    }

    @Test
    void theOtherPersonCanNoLongerReadTheConversation(){
        long conversation = insertConversation(deleted, other);
        insertMessage(conversation, deleted, "hello");

        userService.deleteUser(deleted, PASSWORD);

        // GET /api/messages/{id} and STOMP SEND both go through this lookup: 404 now (it was 400 before Phase 8).
        assertThatThrownBy(() -> conversationService.getConversationForUser(conversation, other))
            .isInstanceOf(com.datingapp.backend.exception.ResourceNotFoundException.class);
    }

    // ---------------------------------------------------------------- after commit

    @Test
    void photoFilesAreDeletedAfterCommitAndOpenChatsAreTold(){
        insertImage(deleted, "/uploads/p1.jpg");
        insertImage(deleted, "/uploads/p2.png");
        long conversation = insertConversation(deleted, other);

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            userService.deleteUser(deleted, PASSWORD);
            // Still inside the transaction: nothing outside the database has happened yet.
            verifyNoInteractions(storage);
            verifyNoInteractions(messagingTemplate);
        });

        verify(storage).removeFile("/uploads/p1.jpg");
        verify(storage).removeFile("/uploads/p2.png");
        verify(messagingTemplate).convertAndSend(eq("/topic/conversations/" + conversation),
            eq((Object) Map.of("type", ConversationsDeletedListener.TYPE, "conversationId", conversation)));
    }

    @Test
    void aRollbackKeepsTheAccountItsFilesAndItsChats(){
        insertImage(deleted, "/uploads/kept.jpg");
        long conversation = insertConversation(deleted, other);

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            userService.deleteUser(deleted, PASSWORD);
            status.setRollbackOnly();
        });

        verify(storage, never()).removeFile(anyString());
        verifyNoInteractions(messagingTemplate);
        assertThat(count("users WHERE id = ? AND deleted_at IS NULL", deleted)).isOne();
        assertThat(count("user_images WHERE user_id = ?", deleted)).isOne();
        assertThat(count("conversations WHERE id = ?", conversation)).isOne();
        assertThat(count("file_deletions")).isZero();
    }

    // ---------------------------------------------------------------- helpers (columns from the migrations)

    private long insertUser(String username, String email){
        return insert("INSERT INTO users (birth_date, username, email, password, approved, banned, "
                + "role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, ?, b'1', b'0', 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            username, email, hash);
    }

    private void insertImage(long userId, String url){
        jdbc.update("INSERT INTO user_images (user_id, image_url, moderation_status) VALUES (?, ?, 'APPROVED')", userId, url);
    }

    private long insertConversation(long a, long b){
        return insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) "
            + "VALUES (?, ?, NOW(6), b'0', b'0')", Math.min(a, b), Math.max(a, b));
    }

    private void insertMessage(long conversationId, long senderId, String content){
        jdbc.update("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) "
            + "VALUES (?, ?, ?, NOW(6), b'0', b'0')", conversationId, senderId, content);
    }

    private long insertComplaint(long complainant, long complained){
        return insert("INSERT INTO complaints (complainant_id, complained_id, reason, complaint_date) "
            + "VALUES (?, ?, 'reason', NOW(6))", complainant, complained);
    }

    private void insertRefreshToken(String subject, long userId, String familyId){
        jdbc.update("INSERT INTO refresh_tokens (token_hash, subject, account_type, account_id, family_id, expiry_date, revoked, created_at) "
                + "VALUES (?, ?, 'USER', ?, ?, NOW(6) + INTERVAL 1 DAY, b'0', NOW(6))",
            UUID.randomUUID().toString().replace("-", ""), subject, userId, familyId);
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
