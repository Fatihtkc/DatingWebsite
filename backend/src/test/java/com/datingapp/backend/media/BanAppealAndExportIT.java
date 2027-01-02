package com.datingapp.backend.media;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.EmailService;
import com.datingapp.backend.support.MySqlIntegrationTest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** V21: a banned member's appeal from the login page to the e-mailed answer, and the download of one's own data. */
@MySqlIntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"file.upload-dir=target/photo-moderation-it-uploads-${it.fork:0}"})
class BanAppealAndExportIT {

    private static final Path FOLDER = Path.of("target/photo-moderation-it-uploads-" + System.getProperty("it.fork", "0")).toAbsolutePath();
    private static final String PASSWORD = "Password-12345";
    private static final String QUEUE = "/api/moderation/appeals";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper json;
    @MockitoBean private EmailService emailService;

    private String suffix;
    private long member;
    private long other;
    private long moderator;
    private long colleague;
    private long manager;

    @BeforeEach
    void accounts(){
        suffix = UUID.randomUUID().toString().substring(0, 8);
        member = insertUser("member");
        jdbc.update("UPDATE users SET language = 'de' WHERE id = ?", member);
        other = insertUser("other");
        moderator = insertStaff("moderators", "MODERATOR", "first");
        colleague = insertStaff("moderators", "MODERATOR", "second");
        manager = insertStaff("managers", "MANAGER", "boss");
    }

    @AfterEach
    void cleanUp(){
        jdbc.update("DELETE FROM complaints WHERE complainant_id = ?", member);
        jdbc.update("DELETE FROM login_attempts WHERE identifier LIKE ?", "%" + suffix + "%");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", member, other);
        jdbc.update("DELETE FROM moderators WHERE id IN (?, ?)", moderator, colleague);
        jdbc.update("DELETE FROM managers WHERE id = ?", manager);
    }

    @Test
    void somebodyElseDecidesAnAppealAndTheAnswerIsMailed() throws Exception {
        code(appeal(PASSWORD), 409, "NOT_BANNED");
        ban(moderator);
        code(appeal("WrongPassword-1"), 401, "INVALID_CREDENTIALS");
        appeal(PASSWORD).andExpect(status().isCreated());
        code(appeal(PASSWORD), 409, "ALREADY_APPEALED");

        long id = openAppeal();
        as(get(QUEUE).param("size", "50"), Role.MODERATOR, colleague).andExpect(status().isOk())
            .andExpect(jsonPath("$.content[?(@.id == " + id + ")].message").value("It was not me"))
            .andExpect(jsonPath("$.content[?(@.id == " + id + ")].reason").value("SPAM"))
            .andExpect(jsonPath("$.content[?(@.id == " + id + ")].bannedBy.id").value((int) moderator))
            .andExpect(jsonPath("$.content[?(@.id == " + id + ")].user.id").value((int) member));

        code(as(put(QUEUE + "/" + id + "/reject"), Role.MODERATOR, moderator), 409, "OWN_DECISION");
        as(put(QUEUE + "/" + id + "/reject"), Role.MODERATOR, colleague).andExpect(status().isNoContent());
        code(as(put(QUEUE + "/" + id + "/accept"), Role.MANAGER, manager), 409, "CONFLICT");
        code(appeal(PASSWORD), 409, "ALREADY_APPEALED"); // one per ban
        verify(emailService, timeout(5000)).sendAppealDecisionEmail(email("member"), false, "de");
        assertThat(banned()).isTrue();
        verifyNoMoreInteractions(emailService);
    }

    @Test
    void acceptingLiftsTheBanAndANewBanCanBeAppealedAgain() throws Exception {
        ban(moderator);
        appeal(PASSWORD).andExpect(status().isCreated());
        as(put(QUEUE + "/" + openAppeal() + "/accept"), Role.MANAGER, manager).andExpect(status().isNoContent());
        verify(emailService, timeout(5000)).sendAppealDecisionEmail(email("member"), true, "de");
        assertThat(banned()).isFalse();
        assertThat(jdbc.queryForObject("SELECT decision FROM account_decisions WHERE user_id = ? ORDER BY id DESC LIMIT 1", String.class, member)).isEqualTo("BAN_LIFTED");

        ban(moderator);
        appeal(PASSWORD).andExpect(status().isCreated());
        // Lifting the ban from the member's page answers the appeal, too.
        as(put("/api/moderation/approve-user/" + member), Role.MODERATOR, moderator).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ban_appeals WHERE user_id = ? AND status = 'ACCEPTED'", Long.class, member)).isEqualTo(2);
        verify(emailService, timeout(5000).times(2)).sendAppealDecisionEmail(email("member"), true, "de");
    }

    @Test
    void liftingTheBanOfAMemberWhoWasNeverApprovedDoesNotApproveThem() throws Exception {
        jdbc.update("UPDATE users SET approved = b'0' WHERE id = ?", member);
        ban(moderator);
        appeal(PASSWORD).andExpect(status().isCreated());
        as(put(QUEUE + "/" + openAppeal() + "/accept"), Role.MODERATOR, colleague).andExpect(status().isNoContent());
        assertThat(banned()).isFalse();
        assertThat(jdbc.queryForObject("SELECT approved FROM users WHERE id = ?", Boolean.class, member)).isFalse();
    }

    @Test
    void aMemberDownloadsTheirOwnDataAndPhotosOnly() throws Exception {
        Files.createDirectories(FOLDER);
        String mine = photo(member);
        String theirs = photo(other);
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", member, other, other, member);
        jdbc.update("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(member, other), Math.max(member, other));
        jdbc.update("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) VALUES (?, ?, NOW(6), b'0', b'0')",
            Math.min(member, other), Math.max(member, other));
        long conversation = jdbc.queryForObject("SELECT id FROM conversations WHERE user1_id = ?", Long.class, Math.min(member, other));
        jdbc.update("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES (?, ?, 'my words', NOW(6), b'0', b'0'), (?, ?, 'their words', NOW(6), b'0', b'0')",
            conversation, member, conversation, other);

        code(export("WrongPassword-1"), 400, "INVALID_PASSWORD");
        byte[] body = export(PASSWORD).andExpect(status().isOk()).andExpect(header().string("Content-Type", "application/zip"))
            .andExpect(header().string("Cache-Control", "no-store")).andReturn().getResponse().getContentAsByteArray();

        Map<String, byte[]> files = unzip(body);
        assertThat(files.keySet()).containsExactlyInAnyOrder("data.json", "photos/" + mine);
        String text = new String(files.get("data.json"), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(text).contains("my words").doesNotContain("their words", theirs, "$2a$", email("other"));
        JsonNode data = json.readTree(text);
        assertThat(data.at("/profile/email").asString()).isEqualTo(email("member"));
        assertThat(data.at("/profile/latitude").asDouble()).isEqualTo(-20.0);
        assertThat(data.at("/profile/approved").isBoolean()).isTrue();
        assertThat(data.at("/likes/0/username").asString()).isEqualTo("appeal_other_" + suffix);
        assertThat(data.at("/likes").size()).isOne();
        assertThat(data.at("/matches/0/username").asString()).isEqualTo("appeal_other_" + suffix);
        assertThat(data.at("/messagesSent/0/to").asString()).isEqualTo("appeal_other_" + suffix);
        assertThat(data.at("/photos/0/file").asString()).isEqualTo(mine);
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions appeal(String password) throws Exception {
        String body = json.writeValueAsString(Map.of("email", email("member"), "password", password, "message", "It was not me"));
        String address = "10." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250); // the rule is per address
        return mockMvc.perform(post("/api/auth/appeal").contentType(MediaType.APPLICATION_JSON).content(body).with(request -> {
            request.setRemoteAddr(address);
            return request;
        }));
    }

    private ResultActions export(String password) throws Exception {
        return as(post("/api/users/me/export").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}"), Role.USER, member);
    }

    private void ban(long by) throws Exception {
        as(put("/api/moderation/ban-user/" + member).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"SPAM\"}"), Role.MODERATOR, by).andExpect(status().isOk());
    }

    private boolean banned(){
        return jdbc.queryForObject("SELECT banned FROM users WHERE id = ?", Boolean.class, member);
    }

    private long openAppeal(){
        return jdbc.queryForObject("SELECT id FROM ban_appeals WHERE user_id = ? AND status = 'OPEN'", Long.class, member);
    }

    private static void code(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static Map<String, byte[]> unzip(byte[] body) throws Exception {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(body))){
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()){
                files.put(entry.getName(), zip.readAllBytes());
            }
        }
        return files;
    }

    private String photo(long owner) throws Exception {
        String name = UUID.randomUUID() + ".jpg";
        Files.writeString(FOLDER.resolve(name), "photo of " + owner);
        jdbc.update("INSERT INTO user_images (user_id, image_url, moderation_status) VALUES (?, ?, 'APPROVED')", owner, "/uploads/" + name);
        return name;
    }

    private ResultActions as(AbstractMockHttpServletRequestBuilder<?> request, Role role, long id) throws Exception {
        String table = switch (role){ case USER -> "users"; case MODERATOR -> "moderators"; case MANAGER -> "managers"; };
        Map<String, Object> row = jdbc.queryForMap("SELECT email, token_version FROM " + table + " WHERE id = ?", id);
        return mockMvc.perform(request.header("Authorization", "Bearer " + jwtUtil.generateJwtToken(
            new CustomUserDetails(id, (String) row.get("email"), "x", role, false, ((Number) row.get("token_version")).intValue()))));
    }

    private String email(String name){
        return "appeal-" + name + "-" + suffix + "@example.test";
    }

    private long insertStaff(String table, String role, String name){
        jdbc.update("INSERT INTO " + table + " (email, phone, password, role) VALUES (?, ?, 'x', ?)", email(name), name + suffix, role);
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE email = ?", Long.class, email(name));
    }

    private long insertUser(String name){
        jdbc.update("INSERT INTO users (birth_date, username, email, password, first_name, approved, banned, role, location_point) "
            + "VALUES ('1990-05-17', ?, ?, ?, ?, b'1', b'0', 'USER', ST_SRID(POINT(-60, -20), 4326))", "appeal_" + name + "_" + suffix, email(name), passwordEncoder.encode(PASSWORD), name);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email(name));
    }
}
