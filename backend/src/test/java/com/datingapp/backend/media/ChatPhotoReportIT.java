package com.datingapp.backend.media;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.support.MySqlIntegrationTest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V14 (2026-12-21), with MySQL, real files and real tokens: with the manual provider (the test profile's default)
 * a chat photo is sent without screening and never reaches staff; its recipient can report it; the report is a
 * CHAT_PHOTO complaint whose evidence is a staff-only copy that outlives the conversation; moderators list such
 * reports separately and can ban the sender. No AWS call is made.
 */
@MySqlIntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"file.upload-dir=target/chat-photo-report-it-uploads-${it.fork:0}"})
class ChatPhotoReportIT {

    private static final Path FOLDER = Path.of("target/chat-photo-report-it-uploads-" + System.getProperty("it.fork", "0")).toAbsolutePath();

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectMapper objectMapper;

    private String suffix;
    private long ann;
    private long bob;
    private long cara;
    private long moderator;
    private long conversation;

    @BeforeEach
    void members() throws Exception {
        Files.createDirectories(FOLDER);
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ann = insertUser("ann");
        bob = insertUser("bob");
        cara = insertUser("cara");
        jdbc.update("INSERT INTO moderators (email, phone, password, role) VALUES (?, ?, 'x', 'MODERATOR')", email("mod"), "+93-" + suffix);
        moderator = jdbc.queryForObject("SELECT id FROM moderators WHERE email = ?", Long.class, email("mod"));
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", ann, bob, bob, ann);
        jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(ann, bob), Math.max(ann, bob));
        jdbc.update("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')",
            Math.min(ann, bob), Math.max(ann, bob));
        conversation = jdbc.queryForObject("SELECT id FROM conversations WHERE user1_id = ? AND user2_id = ?", Long.class, Math.min(ann, bob), Math.max(ann, bob));
    }

    @AfterEach
    void cleanUp(){
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/%'");
        jdbc.update("DELETE FROM complaint_images WHERE complaint_id IN (SELECT id FROM complaints WHERE complainant_id IN (?, ?, ?))", ann, bob, cara);
        jdbc.update("DELETE FROM complaints WHERE complainant_id IN (?, ?, ?)", ann, bob, cara);
        jdbc.update("DELETE FROM notifications WHERE recipient_id IN (?, ?, ?)", ann, bob, cara);
        jdbc.update("DELETE FROM conversations WHERE user1_id IN (?, ?, ?) OR user2_id IN (?, ?, ?)", ann, bob, cara, ann, bob, cara);
        jdbc.update("DELETE FROM matches WHERE user1_id IN (?, ?, ?) OR user2_id IN (?, ?, ?)", ann, bob, cara, ann, bob, cara);
        jdbc.update("DELETE FROM user_likes WHERE liker_id IN (?, ?, ?)", ann, bob, cara);
        jdbc.update("DELETE FROM user_blocks WHERE blocker_id IN (?, ?, ?)", ann, bob, cara);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", ann, bob, cara);
        jdbc.update("DELETE FROM moderators WHERE id = ?", moderator);
    }

    @Test
    void withTheManualProviderAChatPhotoIsSentUnscreenedAndOnlyTheTwoMembersSeeIt() throws Exception {
        MockMultipartFile image = new MockMultipartFile("image", "beach.png", "image/png", png());

        String body = mockMvc.perform(as(multipart("/api/conversations/" + conversation + "/images").file(image), Role.USER, bob))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.isImage").value(true))
            .andReturn().getResponse().getContentAsString();
        String url = objectMapper.readTree(body).get("content").asText();

        assertThat(count("SELECT COUNT(*) FROM user_images WHERE image_url = ?", url)).as("never a photo to review").isZero();
        mockMvc.perform(as(get(url), Role.USER, ann)).andExpect(status().isOk());
        mockMvc.perform(as(get(url), Role.USER, bob)).andExpect(status().isOk());
        mockMvc.perform(as(get(url), Role.USER, cara)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(url), Role.MODERATOR, moderator)).andExpect(status().isNotFound());
        mockMvc.perform(as(get("/api/moderation/pending-images"), Role.MODERATOR, moderator))
            .andExpect(status().isOk()).andExpect(jsonPath("$.content[*].imageUrl", not(hasItem(url))));
    }

    @Test
    void theRecipientReportsAPhotoAndModeratorsReviewItUnderChatPhotosAndBanTheSender() throws Exception {
        long message = photoFromBob();
        String original = jdbc.queryForObject("SELECT image_url FROM messages WHERE id = ?", String.class, message);

        String body = mockMvc.perform(as(post("/api/complaints/chat-photo"), Role.USER, ann)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":" + conversation + ",\"messageId\":" + message + ",\"reason\":\"Not something I wanted to see\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.category").value("CHAT_PHOTO"))
            .andExpect(jsonPath("$.messageId").value(message))
            .andExpect(jsonPath("$.status").value("OPEN"))
            .andExpect(jsonPath("$.complainant.id").value(ann))
            .andExpect(jsonPath("$.complained.id").value(bob))
            .andExpect(jsonPath("$.reason").value("Not something I wanted to see"))
            .andReturn().getResponse().getContentAsString();
        JsonNode complaint = objectMapper.readTree(body);
        long complaintId = complaint.get("id").asLong();
        String evidence = complaint.get("images").get(0).get("imageUrl").asText();

        assertThat(evidence).as("a copy, not the chat photo itself").isNotEqualTo(original);
        assertThat(Files.readAllBytes(fileOf(evidence))).isEqualTo(Files.readAllBytes(fileOf(original)));
        mockMvc.perform(as(get(evidence), Role.MODERATOR, moderator)).andExpect(status().isOk());
        mockMvc.perform(as(get(evidence), Role.USER, ann)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(evidence), Role.USER, bob)).andExpect(status().isNotFound());

        // Listed under its own category, and not among the member reports.
        mockMvc.perform(as(get("/api/complaints").param("category", "CHAT_PHOTO"), Role.MODERATOR, moderator))
            .andExpect(status().isOk()).andExpect(jsonPath("$.content[*].id", hasItem((int) complaintId)));
        mockMvc.perform(as(get("/api/complaints").param("category", "PROFILE"), Role.MODERATOR, moderator))
            .andExpect(status().isOk()).andExpect(jsonPath("$.content[*].id", not(hasItem((int) complaintId))));

        // The conversation goes (a block, an account deletion): the report and its evidence stay.
        jdbc.update("DELETE FROM conversations WHERE id = ?", conversation);
        mockMvc.perform(as(get(evidence), Role.MODERATOR, moderator)).andExpect(status().isOk());
        mockMvc.perform(as(get("/api/complaints/" + complaintId), Role.MODERATOR, moderator))
            .andExpect(status().isOk()).andExpect(jsonPath("$.images[0].imageUrl").value(evidence));

        // The moderator bans the sender (the existing action).
        mockMvc.perform(as(put("/api/moderation/ban-user/" + bob).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"INAPPROPRIATE_CONTENT\"}"), Role.MODERATOR, moderator)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT banned FROM users WHERE id = ?", Boolean.class, bob)).isTrue();
    }

    @Test
    void aReportFollowsTheConversationRules() throws Exception {
        long photo = photoFromBob();
        long text = textFromBob();

        // A reason is optional.
        mockMvc.perform(report(ann, conversation, photo, null)).andExpect(status().isCreated()).andExpect(jsonPath("$.reason").doesNotExist());
        // Once per member and photo.
        mockMvc.perform(report(ann, conversation, photo, null)).andExpect(status().isConflict());
        // Not one's own photo.
        mockMvc.perform(report(bob, conversation, photo, null)).andExpect(status().isBadRequest());
        // Not a stranger to the conversation, not a text message, not a message of another conversation.
        mockMvc.perform(report(cara, conversation, photo, null)).andExpect(status().isNotFound());
        mockMvc.perform(report(ann, conversation, text, null)).andExpect(status().isNotFound());
        mockMvc.perform(report(ann, conversation + 100000, photo, null)).andExpect(status().isNotFound());

        assertThat(count("SELECT COUNT(*) FROM complaints WHERE message_id = ?", photo)).isEqualTo(1);
    }

    @Test
    void acrossABlockNothingCanBeReported() throws Exception {
        long photo = photoFromBob();
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, NOW(6))", bob, ann);

        mockMvc.perform(report(ann, conversation, photo, "after a block")).andExpect(status().isNotFound());
        assertThat(count("SELECT COUNT(*) FROM complaints WHERE message_id = ?", photo)).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private AbstractMockHttpServletRequestBuilder<?> report(long reporter, long conversationId, long messageId, String reason){
        String json = "{\"conversationId\":" + conversationId + ",\"messageId\":" + messageId
            + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}";
        return as(post("/api/complaints/chat-photo"), Role.USER, reporter).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private long photoFromBob() throws Exception {
        String name = UUID.randomUUID() + ".png";
        Files.write(FOLDER.resolve(name), png());
        String url = MediaUrls.forFileName(name);
        jdbc.update("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read, image_url) VALUES (?, ?, ?, NOW(6), b'1', b'0', ?)",
            conversation, bob, url, url);
        return jdbc.queryForObject("SELECT id FROM messages WHERE image_url = ?", Long.class, url);
    }

    private long textFromBob(){
        String content = "hello " + UUID.randomUUID();
        jdbc.update("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES (?, ?, ?, NOW(6), b'0', b'0')",
            conversation, bob, content);
        return jdbc.queryForObject("SELECT id FROM messages WHERE content = ?", Long.class, content);
    }

    private static Path fileOf(String url){
        return FOLDER.resolve(url.substring(MediaUrls.PREFIX.length()));
    }

    private AbstractMockHttpServletRequestBuilder<?> as(AbstractMockHttpServletRequestBuilder<?> request, Role role, long id){
        String table = role == Role.USER ? "users" : "moderators";
        String address = jdbc.queryForObject("SELECT email FROM " + table + " WHERE id = ?", String.class, id);
        String token = jwtUtil.generateJwtToken(new CustomUserDetails(id, address, "x", role, false, 0));
        return request.header("Authorization", "Bearer " + token);
    }

    private String email(String name){
        return "chatreport-" + name + "-" + suffix + "@example.test";
    }

    private long insertUser(String name){
        jdbc.update("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, role, location_point) "
            + "VALUES ('1990-05-17', ?, ?, 'x', ?, 'Test', b'1', b'0', 'USER', ST_SRID(POINT(29, 41), 4326))",
            "chatreport_" + name + "_" + suffix, email(name), name);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email(name));
    }

    /** A synthetic 64x64 PNG (a flat colour, no person). */
    private static byte[] png() throws Exception {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 64; x++){
            for (int y = 0; y < 64; y++){
                image.setRGB(x, y, 0x2E8B57);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private long count(String sql, Object... args){
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}
