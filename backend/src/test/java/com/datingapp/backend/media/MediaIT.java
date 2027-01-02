package com.datingapp.backend.media;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 end to end, with MySQL, real files and real tokens: the access matrix of /uploads/{name}, rejecting a
 * photo (served no more at once, file deleted after commit, row kept REJECTED), and the outbox retry job.
 * Uses its own upload folder (target/media-it-uploads). Not @Transactional; rows and files are removed afterwards.
 */
@MySqlIntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"file.upload-dir=target/media-it-uploads-${it.fork:0}"})
class MediaIT {

    private static final Path FOLDER = Path.of("target/media-it-uploads-" + System.getProperty("it.fork", "0")).toAbsolutePath();

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private UserImageService userImageService;
    @Autowired private FileDeletionService fileDeletionService;

    private String suffix;
    private long owner;
    private long otherMember;
    private long moderator;

    @BeforeEach
    void accounts() throws Exception {
        Files.createDirectories(FOLDER);
        suffix = UUID.randomUUID().toString().substring(0, 8);
        owner = insertUser("owner");
        otherMember = insertUser("other");
        jdbc.update("INSERT INTO moderators (email, phone, password, role) VALUES (?, ?, 'x', 'MODERATOR')",
            "mediait-mod-" + suffix + "@example.test", "+90-" + suffix);
        moderator = jdbc.queryForObject("SELECT id FROM moderators WHERE email = ?", Long.class, "mediait-mod-" + suffix + "@example.test");
    }

    @AfterEach
    void cleanUp(){
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/%'");
        jdbc.update("DELETE FROM complaint_images WHERE image_url LIKE '/uploads/%' AND complaint_id IN (SELECT id FROM complaints WHERE reason = 'media-it')");
        jdbc.update("DELETE FROM complaints WHERE reason = 'media-it'");
        jdbc.update("DELETE FROM users WHERE email LIKE ?", "mediait-%-" + suffix + "@example.test");
        jdbc.update("DELETE FROM moderators WHERE email LIKE ?", "mediait-%-" + suffix + "@example.test");
    }

    @Test
    void theAccessMatrixHoldsForRealRequests() throws Exception {
        String approved = memberPhoto(owner, ModerationStatus.APPROVED);
        String pending = memberPhoto(owner, ModerationStatus.PENDING);
        String evidence = evidencePhoto();
        String staffPhoto = staffPhoto();

        // Approved: anyone, publicly cacheable for an hour.
        mockMvc.perform(get(approved)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "max-age=3600, public"));

        // Pending: the owner and staff, never cached; nobody else.
        mockMvc.perform(get(pending)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(pending), Role.USER, otherMember)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(pending), Role.USER, owner)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store, private"));
        mockMvc.perform(as(get(pending), Role.MODERATOR, moderator)).andExpect(status().isOk());

        // Complaint evidence: staff only.
        mockMvc.perform(as(get(evidence), Role.USER, owner)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(evidence), Role.MODERATOR, moderator)).andExpect(status().isOk());

        // Staff photo: any signed-in account.
        mockMvc.perform(get(staffPhoto)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(staffPhoto), Role.USER, otherMember)).andExpect(status().isOk());

        // A file on disk that no row refers to: nobody.
        String orphan = writeFile();
        mockMvc.perform(as(get(orphan), Role.MODERATOR, moderator)).andExpect(status().isNotFound());
    }

    @Test
    void aRejectedPhotoStopsBeingServedAtOnceAndItsFileIsDeletedAfterCommit() throws Exception {
        String url = memberPhoto(owner, ModerationStatus.APPROVED);
        Long imageId = jdbc.queryForObject("SELECT id FROM user_images WHERE image_url = ?", Long.class, url);
        mockMvc.perform(get(url)).andExpect(status().isOk());

        userImageService.rejectImage(imageId, com.datingapp.backend.enums.PhotoRejectionReason.NUDITY, new CustomUserDetails(moderator, "mediait-mod-" + suffix + "@example.test", "x", Role.MODERATOR, false, 0));

        mockMvc.perform(get(url)).andExpect(status().isNotFound());
        assertThat(Files.exists(fileOf(url))).as("deleted after commit").isFalse();
        assertThat(jdbc.queryForObject("SELECT moderation_status FROM user_images WHERE id = ?", String.class, imageId)).isEqualTo("REJECTED");
        assertThat(count("SELECT COUNT(*) FROM file_deletions WHERE file_url = ?", url)).as("outbox row removed once the file is gone").isZero();

        // The owner sees the rejection, without a URL.
        List<ImageDTO> own = userImageService.findOwnImages(owner);
        assertThat(own).singleElement().satisfies(image -> {
            assertThat(image.getModerationStatus()).isEqualTo(ModerationStatus.REJECTED);
            assertThat(image.getImageUrl()).isNull();
        });
    }

    @Test
    void theRetryJobFinishesDeletionsThatWereLeftBehind() throws Exception {
        String leftBehind = writeFile();
        jdbc.update("INSERT INTO file_deletions (file_url, requested_at, attempts, next_attempt_at, last_error) VALUES (?, ?, 1, ?, 'FileStorageException')",
            leftBehind, LocalDateTime.now().minusMinutes(10), LocalDateTime.now().minusMinutes(1));
        jdbc.update("INSERT INTO file_deletions (file_url, requested_at, attempts, next_attempt_at) VALUES ('/uploads/not-ours.txt', ?, 0, ?)",
            LocalDateTime.now(), LocalDateTime.now().minusMinutes(1));

        int tried = fileDeletionService.retryDue();

        assertThat(tried).isGreaterThanOrEqualTo(2);
        assertThat(Files.exists(fileOf(leftBehind))).isFalse();
        assertThat(count("SELECT COUNT(*) FROM file_deletions WHERE file_url IN (?, '/uploads/not-ours.txt')", leftBehind))
            .as("done, or nothing a retry could ever delete").isZero();
    }

    // ------------------------------------------------------------------ helpers

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, Role role, long id){
        String email = role == Role.USER
            ? jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id)
            : jdbc.queryForObject("SELECT email FROM moderators WHERE id = ?", String.class, id);
        String token = jwtUtil.generateJwtToken(new CustomUserDetails(id, email, "x", role, false, 0));
        return request.header("Authorization", "Bearer " + token);
    }

    private long insertUser(String name){
        String email = "mediait-" + name + "-" + suffix + "@example.test";
        jdbc.update("INSERT INTO users (birth_date, username, email, password, approved, banned, role, location_point) "
            + "VALUES ('1990-05-17', ?, ?, 'x', b'1', b'0', 'USER', ST_SRID(POINT(29, 41), 4326))", "mediait_" + name + "_" + suffix, email);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private String memberPhoto(long userId, ModerationStatus status) throws Exception {
        String url = writeFile();
        jdbc.update("INSERT INTO user_images (user_id, image_url, moderation_status) VALUES (?, ?, ?)", userId, url, status.name());
        return url;
    }

    private String evidencePhoto() throws Exception {
        String url = writeFile();
        jdbc.update("INSERT INTO complaints (complainant_id, complained_id, reason, complaint_date) VALUES (?, ?, 'media-it', NOW(6))", otherMember, owner);
        Long complaint = jdbc.queryForObject("SELECT MAX(id) FROM complaints WHERE reason = 'media-it'", Long.class);
        jdbc.update("INSERT INTO complaint_images (complaint_id, image_url) VALUES (?, ?)", complaint, url);
        return url;
    }

    private String staffPhoto() throws Exception {
        String url = writeFile();
        jdbc.update("UPDATE moderators SET image_url = ? WHERE id = ?", url, moderator);
        return url;
    }

    private static String writeFile() throws Exception {
        String name = UUID.randomUUID() + ".jpg";
        Files.write(FOLDER.resolve(name), new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01});
        return MediaUrls.forFileName(name);
    }

    private static Path fileOf(String url){
        return FOLDER.resolve(url.substring(MediaUrls.PREFIX.length()));
    }

    private long count(String sql, Object... args){
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}
