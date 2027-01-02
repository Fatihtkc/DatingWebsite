package com.datingapp.backend.media;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import org.springframework.http.MediaType;
import com.datingapp.backend.enums.PhotoRejectionReason;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.AccountDeletionService;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.support.MySqlIntegrationTest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V14 (2026-12-21): manual photo moderation with MySQL and real tokens. Only moderators decide; every decision that
 * changes a photo is recorded with the moderator and the time; repeated and concurrent decisions stay consistent;
 * a pending or rejected photo is never shown to other members; the history outlives a photo replacement but not
 * the account. The test profile runs the default (manual) provider: nothing reaches AWS.
 */
@MySqlIntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"file.upload-dir=target/photo-moderation-it-uploads-${it.fork:0}"})
class PhotoModerationIT {

    private static final Path FOLDER = Path.of("target/photo-moderation-it-uploads-" + System.getProperty("it.fork", "0")).toAbsolutePath();
    private static final String PASSWORD = "PhotoReview12345";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private UserImageService userImageService;
    @Autowired private AccountDeletionService accountDeletionService;
    @Autowired private PasswordEncoder passwordEncoder;

    private String suffix;
    private long owner;
    private long otherMember;
    private long moderator;
    private long manager;

    @BeforeEach
    void accounts() throws Exception {
        Files.createDirectories(FOLDER);
        suffix = UUID.randomUUID().toString().substring(0, 8);
        owner = insertUser("owner");
        otherMember = insertUser("other");
        jdbc.update("UPDATE users SET password = ? WHERE id = ?", passwordEncoder.encode(PASSWORD), owner);
        jdbc.update("INSERT INTO moderators (email, phone, password, role, first_name, last_name) VALUES (?, ?, 'x', 'MODERATOR', 'Mia', 'Mod')",
            email("mod"), "+91-" + suffix);
        moderator = jdbc.queryForObject("SELECT id FROM moderators WHERE email = ?", Long.class, email("mod"));
        jdbc.update("INSERT INTO managers (email, phone, password, role) VALUES (?, ?, 'x', 'MANAGER')", email("mgr"), "+92-" + suffix);
        manager = jdbc.queryForObject("SELECT id FROM managers WHERE email = ?", Long.class, email("mgr"));
    }

    @AfterEach
    void cleanUp(){
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/%'");
        jdbc.update("DELETE FROM notifications WHERE recipient_id IN (?, ?)", owner, otherMember);
        jdbc.update("DELETE FROM photo_reviews WHERE user_id IN (?, ?)", owner, otherMember);
        jdbc.update("DELETE FROM user_images WHERE user_id IN (?, ?)", owner, otherMember);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, otherMember);
        jdbc.update("DELETE FROM moderators WHERE id = ?", moderator);
        jdbc.update("DELETE FROM managers WHERE id = ?", manager);
    }

    @Test
    void aModeratorApprovesAPendingPhotoAndTheDecisionIsRecorded() throws Exception {
        String url = memberPhoto(ModerationStatus.PENDING);
        long imageId = imageId(url);

        // Pending: not on the profile, not served to anyone but the owner and staff.
        mockMvc.perform(as(get("/api/users/" + owner + "/images"), Role.USER, otherMember))
            .andExpect(status().isOk()).andExpect(jsonPath("$[*].imageUrl", not(hasItem(url))));
        mockMvc.perform(as(get(url), Role.USER, otherMember)).andExpect(status().isNotFound());

        mockMvc.perform(as(put(approve(imageId)), Role.MODERATOR, moderator)).andExpect(status().isNoContent());

        Map<String, Object> row = jdbc.queryForMap("SELECT moderation_status, reviewed_by_type, reviewed_by_id, reviewed_at FROM user_images WHERE id = ?", imageId);
        assertThat(row.get("moderation_status")).isEqualTo("APPROVED");
        assertThat(row.get("reviewed_by_type")).isEqualTo("MODERATOR");
        assertThat(((Number) row.get("reviewed_by_id")).longValue()).isEqualTo(moderator);
        assertThat(row.get("reviewed_at")).isNotNull();
        assertThat(reviews(imageId)).containsExactly("PENDING>APPROVED by MODERATOR " + moderator);

        // Approved: on the profile and served.
        mockMvc.perform(as(get("/api/users/" + owner + "/images"), Role.USER, otherMember))
            .andExpect(status().isOk()).andExpect(jsonPath("$[*].imageUrl", hasItem(url)));
        mockMvc.perform(as(get(url), Role.USER, otherMember)).andExpect(status().isOk());

        // Repeating it changes nothing and records nothing.
        mockMvc.perform(as(put(approve(imageId)), Role.MODERATOR, moderator)).andExpect(status().isNoContent());
        assertThat(reviews(imageId)).hasSize(1);

        // Staff read the history, newest first, with the moderator's name.
        mockMvc.perform(as(get("/api/moderation/image-reviews").param("imageId", String.valueOf(imageId)), Role.MANAGER, manager))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].imageId").value(imageId))
            .andExpect(jsonPath("$.content[0].previousStatus").value("PENDING"))
            .andExpect(jsonPath("$.content[0].decision").value("APPROVED"))
            .andExpect(jsonPath("$.content[0].reviewer.type").value("MODERATOR"))
            .andExpect(jsonPath("$.content[0].reviewer.id").value(moderator))
            .andExpect(jsonPath("$.content[0].reviewer.name").value("Mia Mod"))
            .andExpect(jsonPath("$.content[0].user.id").value(owner))
            .andExpect(jsonPath("$.content[0].reviewedAt").exists())
            .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void aRejectedPhotoIsNeverShownAndCannotBeApprovedLater() throws Exception {
        String url = memberPhoto(ModerationStatus.PENDING);
        long imageId = imageId(url);

        mockMvc.perform(as(reject(imageId), Role.MODERATOR, moderator)).andExpect(status().isNoContent());

        assertThat(statusOf(imageId)).isEqualTo("REJECTED");
        assertThat(reviews(imageId)).containsExactly("PENDING>REJECTED by MODERATOR " + moderator);

        // V17: the reason is on the owner's photo, in the history and in one notification.
        mockMvc.perform(as(get("/api/users/me/images"), Role.USER, owner)).andExpect(jsonPath("$[0].rejectionReason").value("NO_CLEAR_FACE"));
        mockMvc.perform(as(get("/api/moderation/image-reviews").param("imageId", String.valueOf(imageId)), Role.MANAGER, manager))
            .andExpect(jsonPath("$.content[0].reason").value("NO_CLEAR_FACE"));
        assertThat(count("SELECT COUNT(*) FROM notifications WHERE recipient_id = ? AND type = 'PHOTO_REJECTED' AND related_entity_id = ?", owner, imageId)).isEqualTo(1);

        mockMvc.perform(as(get(url), Role.USER, otherMember)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(url), Role.USER, owner)).andExpect(status().isNotFound());
        mockMvc.perform(as(get("/api/users/" + owner + "/images"), Role.USER, otherMember))
            .andExpect(status().isOk()).andExpect(jsonPath("$[*].imageUrl", not(hasItem(url))));

        // Again: nothing new. Approving it now: 409, nothing changes (its file is gone).
        mockMvc.perform(as(reject(imageId), Role.MODERATOR, moderator)).andExpect(status().isNoContent());
        mockMvc.perform(as(put(approve(imageId)), Role.MODERATOR, moderator))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(statusOf(imageId)).isEqualTo("REJECTED");
        assertThat(reviews(imageId)).hasSize(1);
    }

    @Test
    void anApprovedPhotoCanBeTakenDownAndTheTakedownIsRecorded() throws Exception {
        long imageId = imageId(memberPhoto(ModerationStatus.APPROVED));

        mockMvc.perform(as(reject(imageId), Role.MODERATOR, moderator)).andExpect(status().isNoContent());

        assertThat(statusOf(imageId)).isEqualTo("REJECTED");
        assertThat(reviews(imageId)).containsExactly("APPROVED>REJECTED by MODERATOR " + moderator);
    }

    @Test
    void onlyModeratorsDecideAndOnlyStaffSeeTheQueueAndTheHistory() throws Exception {
        long imageId = imageId(memberPhoto(ModerationStatus.PENDING));

        mockMvc.perform(as(put(approve(imageId)), Role.MANAGER, manager)).andExpect(status().isForbidden());
        mockMvc.perform(as(reject(imageId), Role.MANAGER, manager)).andExpect(status().isForbidden());
        mockMvc.perform(as(put(approve(imageId)), Role.USER, owner)).andExpect(status().isForbidden());
        mockMvc.perform(as(reject(imageId), Role.USER, otherMember)).andExpect(status().isForbidden());
        mockMvc.perform(put(approve(imageId))).andExpect(status().isUnauthorized());
        assertThat(statusOf(imageId)).isEqualTo("PENDING");
        assertThat(reviews(imageId)).isEmpty();

        mockMvc.perform(as(get("/api/moderation/pending-images"), Role.MANAGER, manager)).andExpect(status().isOk());
        mockMvc.perform(as(get("/api/moderation/pending-images"), Role.USER, otherMember)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/moderation/pending-images")).andExpect(status().isUnauthorized());
        mockMvc.perform(as(get("/api/moderation/image-reviews"), Role.USER, owner)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/moderation/image-reviews")).andExpect(status().isUnauthorized());
    }

    @Test
    void aRejectionNeedsAReasonFromTheList() throws Exception {
        long imageId = imageId(memberPhoto(ModerationStatus.PENDING));

        for (String body : List.of("{}", "{\"reason\":\"because\"}")){
            mockMvc.perform(as(put("/api/moderation/images/" + imageId + "/reject").contentType(MediaType.APPLICATION_JSON).content(body), Role.MODERATOR, moderator))
                .andExpect(status().isBadRequest());
        }
        assertThat(statusOf(imageId)).isEqualTo("PENDING");
    }

    @Test
    void concurrentDecisionsOnOnePhotoStayConsistent() throws Exception {
        CustomUserDetails first = moderatorPrincipal();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++){
                // Approve and reject at once: whichever runs second sees the first one's decision.
                long imageId = imageId(memberPhoto(ModerationStatus.PENDING));
                CountDownLatch start = new CountDownLatch(1);
                Future<?> approving = pool.submit(() -> { await(start); try { userImageService.approveImage(imageId, first); } catch (ConflictException expected) { } });
                Future<?> rejecting = pool.submit(() -> { await(start); userImageService.rejectImage(imageId, PhotoRejectionReason.NUDITY, first); });
                start.countDown();
                approving.get(30, TimeUnit.SECONDS);
                rejecting.get(30, TimeUnit.SECONDS);

                assertThat(statusOf(imageId)).isEqualTo("REJECTED");
                List<String> history = reviews(imageId);
                assertThat(history).isIn(
                    List.of("PENDING>REJECTED by MODERATOR " + moderator),
                    List.of("PENDING>APPROVED by MODERATOR " + moderator, "APPROVED>REJECTED by MODERATOR " + moderator));

                // Two approvals at once: exactly one is recorded.
                long other = imageId(memberPhoto(ModerationStatus.PENDING));
                CountDownLatch again = new CountDownLatch(1);
                Future<?> one = pool.submit(() -> { await(again); userImageService.approveImage(other, first); });
                Future<?> two = pool.submit(() -> { await(again); userImageService.approveImage(other, first); });
                again.countDown();
                one.get(30, TimeUnit.SECONDS);
                two.get(30, TimeUnit.SECONDS);
                assertThat(statusOf(other)).isEqualTo("APPROVED");
                assertThat(reviews(other)).containsExactly("PENDING>APPROVED by MODERATOR " + moderator);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void theHistoryOutlivesADeletedPhotoButGoesWithTheAccount() throws Exception {
        long imageId = imageId(memberPhoto(ModerationStatus.PENDING));
        userImageService.approveImage(imageId, moderatorPrincipal());

        mockMvc.perform(as(delete("/api/users/me/images/" + imageId), Role.USER, owner)).andExpect(status().isNoContent());
        assertThat(reviews(imageId)).hasSize(1);
        mockMvc.perform(as(get("/api/moderation/image-reviews").param("imageId", String.valueOf(imageId)), Role.MODERATOR, moderator))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));

        accountDeletionService.deleteAccount(owner, PASSWORD);

        assertThat(count("SELECT COUNT(*) FROM photo_reviews WHERE user_id = ?", owner)).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private static void await(CountDownLatch latch){
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e){
            Thread.currentThread().interrupt();
        }
    }

    private CustomUserDetails moderatorPrincipal(){
        return new CustomUserDetails(moderator, email("mod"), "x", Role.MODERATOR, false, 0);
    }

    private static String approve(long imageId){
        return "/api/moderation/images/" + imageId + "/approve";
    }

    private static MockHttpServletRequestBuilder reject(long imageId){
        return put("/api/moderation/images/" + imageId + "/reject").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"NO_CLEAR_FACE\"}");
    }

    /** The recorded decisions of a photo, oldest first, as "previous>decision by TYPE id". */
    private List<String> reviews(long imageId){
        return new ArrayList<>(jdbc.query("SELECT previous_status, decision, reviewer_type, reviewer_id FROM photo_reviews WHERE image_id = ? ORDER BY id",
            (rs, n) -> rs.getString(1) + ">" + rs.getString(2) + " by " + rs.getString(3) + " " + rs.getLong(4), imageId));
    }

    private String statusOf(long imageId){
        return jdbc.queryForObject("SELECT moderation_status FROM user_images WHERE id = ?", String.class, imageId);
    }

    private long imageId(String url){
        return jdbc.queryForObject("SELECT id FROM user_images WHERE image_url = ?", Long.class, url);
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, Role role, long id){
        String table = switch (role){
            case USER -> "users";
            case MODERATOR -> "moderators";
            case MANAGER -> "managers";
        };
        String address = jdbc.queryForObject("SELECT email FROM " + table + " WHERE id = ?", String.class, id);
        String token = jwtUtil.generateJwtToken(new CustomUserDetails(id, address, "x", role, false, 0));
        return request.header("Authorization", "Bearer " + token);
    }

    private String email(String name){
        return "photoreview-" + name + "-" + suffix + "@example.test";
    }

    private long insertUser(String name){
        jdbc.update("INSERT INTO users (birth_date, username, email, password, first_name, approved, banned, role, location_point) "
            + "VALUES ('1990-05-17', ?, ?, 'x', ?, b'1', b'0', 'USER', ST_SRID(POINT(29, 41), 4326))",
            "photoreview_" + name + "_" + suffix, email(name), name);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email(name));
    }

    private String memberPhoto(ModerationStatus status) throws Exception {
        String name = UUID.randomUUID() + ".jpg";
        Files.write(FOLDER.resolve(name), new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01});
        String url = MediaUrls.forFileName(name);
        jdbc.update("INSERT INTO user_images (user_id, image_url, moderation_status) VALUES (?, ?, ?)", owner, url, status.name());
        return url;
    }

    private long count(String sql, Object... args){
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}
