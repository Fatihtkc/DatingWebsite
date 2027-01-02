package com.datingapp.backend.media;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.AccountDeletionService;
import com.datingapp.backend.support.MySqlIntegrationTest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** V19: pose, selfie, a moderator's decision, who can open the selfie, and when the badge goes again. */
@MySqlIntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"file.upload-dir=target/photo-moderation-it-uploads-${it.fork:0}"})
class ProfileVerificationIT {

    private static final Path FOLDER = Path.of("target/photo-moderation-it-uploads-" + System.getProperty("it.fork", "0")).toAbsolutePath();
    private static final String MINE = "/api/users/me/verification";
    private static final String QUEUE = "/api/moderation/verifications";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private AccountDeletionService accountDeletionService;

    private String suffix;
    private long member;
    private long other;
    private long moderator;
    private long manager;
    private long photo;

    @BeforeEach
    void accounts() throws Exception {
        Files.createDirectories(FOLDER);
        suffix = UUID.randomUUID().toString().substring(0, 8);
        member = insertUser("member");
        other = insertUser("other");
        moderator = insertStaff("moderators", "MODERATOR", "+95-");
        manager = insertStaff("managers", "MANAGER", "+96-");
        photo = insertPhoto();
    }

    @AfterEach
    void cleanUp(){
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/%'");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", member, other); // photos, attempts and notifications cascade
        jdbc.update("DELETE FROM moderators WHERE id = ?", moderator);
        jdbc.update("DELETE FROM managers WHERE id = ?", manager);
    }

    @Test
    void aSelfieInTheGivenPoseIsComparedByAModeratorAndThenDeleted() throws Exception {
        as(get(MINE), Role.USER, member).andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(false)).andExpect(jsonPath("$.status").doesNotExist());

        as(post(MINE), Role.USER, member).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("STARTED")).andExpect(jsonPath("$.pose").exists()).andExpect(jsonPath("$.expiresAt").exists());
        sendSelfie().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.pose").doesNotExist());
        code(as(post(MINE), Role.USER, member), "VERIFICATION_PENDING");

        long id = attempt();
        String selfie = jdbc.queryForObject("SELECT selfie_url FROM profile_verifications WHERE id = ?", String.class, id);
        as(get(selfie), Role.MODERATOR, moderator).andExpect(status().isOk());
        as(get(selfie), Role.MANAGER, manager).andExpect(status().isOk());
        as(get(selfie), Role.USER, other).andExpect(status().isNotFound());
        as(get(selfie), Role.USER, member).andExpect(status().isNotFound());
        mockMvc.perform(get(selfie)).andExpect(status().isNotFound());

        as(get(QUEUE).param("size", "50"), Role.MODERATOR, moderator).andExpect(status().isOk())
            .andExpect(jsonPath("$.content[?(@.id == " + id + ")].user.id").value((int) member))
            .andExpect(jsonPath("$.content[?(@.id == " + id + ")].photos[0].id").value((int) photo));

        as(put(QUEUE + "/" + id + "/approve"), Role.MANAGER, manager).andExpect(status().isForbidden());
        as(put(QUEUE + "/" + id + "/approve"), Role.MODERATOR, moderator).andExpect(status().isNoContent());
        as(put(QUEUE + "/" + id + "/approve"), Role.MODERATOR, moderator).andExpect(status().isNoContent());
        as(put(QUEUE + "/" + id + "/reject").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"WRONG_POSE\"}"), Role.MODERATOR, moderator)
            .andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT selfie_url FROM profile_verifications WHERE id = ?", String.class, id)).isNull();
        assertThat(FOLDER.resolve(selfie.substring("/uploads/".length()))).doesNotExist();
        as(get(selfie), Role.MODERATOR, moderator).andExpect(status().isNotFound());
        as(get("/api/users/" + member), Role.USER, other).andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(true));
        as(get("/api/discover?distanceKm=1"), Role.USER, other).andExpect(jsonPath("$[?(@.id == " + member + ")].verified").value(true));
        assertThat(notifications()).isEqualTo("VERIFICATION_APPROVED");
        code(as(post(MINE), Role.USER, member), "ALREADY_VERIFIED");
    }

    @Test
    void aRefusedMemberLearnsWhyAndCanTryAgain() throws Exception {
        as(post(MINE), Role.USER, member);
        sendSelfie();
        String url = QUEUE + "/" + attempt() + "/reject";
        as(put(url).contentType(MediaType.APPLICATION_JSON).content("{}"), Role.MODERATOR, moderator).andExpect(status().isBadRequest());
        as(put(url).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"FACE_NOT_VISIBLE\"}"), Role.MODERATOR, moderator).andExpect(status().isNoContent());

        as(get(MINE), Role.USER, member).andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.rejectionReason").value("FACE_NOT_VISIBLE"))
            .andExpect(jsonPath("$.verified").value(false));
        assertThat(notifications()).isEqualTo("VERIFICATION_REJECTED");
        as(post(MINE), Role.USER, member).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("STARTED"));
    }

    @Test
    void theSelfieNeedsAPoseThatIsNotTooOldAndAnApprovedPhoto() throws Exception {
        long files = files();
        code(sendSelfie(), "VERIFICATION_NOT_STARTED");

        as(post(MINE), Role.USER, member).andExpect(status().isOk());
        jdbc.update("UPDATE profile_verifications SET started_at = started_at - INTERVAL 16 MINUTE WHERE user_id = ?", member);
        code(sendSelfie(), "VERIFICATION_NOT_STARTED");
        assertThat(files()).as("nothing was stored").isEqualTo(files);

        jdbc.update("UPDATE user_images SET moderation_status = 'PENDING' WHERE id = ?", photo);
        code(as(post(MINE), Role.USER, member), "PHOTO_REQUIRED");
    }

    @Test
    void theBadgeGoesWithTheLastApprovedPhotoOrWhenAPhotoShowsSomeoneElse() throws Exception {
        long second = insertPhoto();
        verify();
        as(delete("/api/users/me/images/" + photo), Role.USER, member).andExpect(status().isNoContent());
        assertThat(isVerified()).as("one compared photo is left").isTrue();
        as(delete("/api/users/me/images/" + second), Role.USER, member).andExpect(status().isNoContent());
        assertThat(isVerified()).isFalse();

        insertPhoto();
        long fake = insertPhoto();
        verify();
        as(put("/api/moderation/images/" + fake + "/reject").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"SOMEONE_ELSE\"}"), Role.MODERATOR, moderator)
            .andExpect(status().isNoContent());
        assertThat(isVerified()).isFalse();
    }

    @Test
    void deletingTheAccountDeletesTheSelfieToo() throws Exception {
        jdbc.update("UPDATE users SET password = ? WHERE id = ?", passwordEncoder.encode("Password-12345"), member);
        as(post(MINE), Role.USER, member);
        sendSelfie().andExpect(status().isOk());
        String selfie = jdbc.queryForObject("SELECT selfie_url FROM profile_verifications WHERE user_id = ?", String.class, member);

        accountDeletionService.deleteAccount(member, "Password-12345");

        assertThat(FOLDER.resolve(selfie.substring("/uploads/".length()))).doesNotExist();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile_verifications WHERE user_id = ?", Integer.class, member)).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions sendSelfie() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", out);
        return as(multipart(MINE + "/selfie").file(new MockMultipartFile("image", "selfie.png", "image/png", out.toByteArray())), Role.USER, member);
    }

    private static void code(ResultActions result, String code) throws Exception {
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(code));
    }

    private long attempt(){
        return jdbc.queryForObject("SELECT MAX(id) FROM profile_verifications WHERE user_id = ?", Long.class, member);
    }

    private String notifications(){
        return jdbc.queryForObject("SELECT GROUP_CONCAT(type) FROM notifications WHERE recipient_id = ?", String.class, member);
    }

    private void verify(){
        jdbc.update("UPDATE users SET verified_at = NOW(6) WHERE id = ?", member);
    }

    private boolean isVerified(){
        return jdbc.queryForObject("SELECT verified_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, member);
    }

    private static long files() throws Exception {
        try (var list = Files.list(FOLDER)){
            return list.count();
        }
    }

    private ResultActions as(AbstractMockHttpServletRequestBuilder<?> request, Role role, long id) throws Exception {
        String table = switch (role){ case USER -> "users"; case MODERATOR -> "moderators"; case MANAGER -> "managers"; };
        String address = jdbc.queryForObject("SELECT email FROM " + table + " WHERE id = ?", String.class, id);
        return mockMvc.perform(request.header("Authorization", "Bearer " + jwtUtil.generateJwtToken(new CustomUserDetails(id, address, "x", role, false, 0))));
    }

    private String email(String name){
        return "verification-" + name + "-" + suffix + "@example.test";
    }

    private long insertPhoto(){
        String url = "/uploads/" + UUID.randomUUID() + ".jpg";
        jdbc.update("INSERT INTO user_images (user_id, image_url, moderation_status) VALUES (?, ?, 'APPROVED')", member, url);
        return jdbc.queryForObject("SELECT id FROM user_images WHERE image_url = ?", Long.class, url);
    }

    private long insertStaff(String table, String role, String phone){
        jdbc.update("INSERT INTO " + table + " (email, phone, password, role) VALUES (?, ?, 'x', ?)", email(role.toLowerCase()), phone + suffix, role);
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE email = ?", Long.class, email(role.toLowerCase()));
    }

    private long insertUser(String name){
        jdbc.update("INSERT INTO users (birth_date, username, email, password, first_name, approved, banned, role, location_point) "
            + "VALUES ('1990-05-17', ?, ?, 'x', ?, b'1', b'0', 'USER', ST_SRID(POINT(-60, -20), 4326))", "verification_" + name + "_" + suffix, email(name), name);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email(name));
    }
}
