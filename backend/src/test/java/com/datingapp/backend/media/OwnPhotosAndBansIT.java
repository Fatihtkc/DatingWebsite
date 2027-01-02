package com.datingapp.backend.media;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.CodedException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.support.MySqlIntegrationTest;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** V17: own photos are added, deleted and ordered one at a time; bans carry a fixed reason and are recorded. */
@MySqlIntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"file.upload-dir=target/photo-moderation-it-uploads-${it.fork:0}"})
class OwnPhotosAndBansIT {

    private static final Path FOLDER = Path.of("target/photo-moderation-it-uploads-" + System.getProperty("it.fork", "0")).toAbsolutePath();

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private UserImageService images;

    private String suffix;
    private long owner;
    private long other;
    private long manager;

    @BeforeEach
    void accounts() throws Exception {
        Files.createDirectories(FOLDER);
        suffix = UUID.randomUUID().toString().substring(0, 8);
        owner = insertUser("owner");
        other = insertUser("other");
        jdbc.update("INSERT INTO managers (email, phone, password, role, first_name, last_name) VALUES (?, ?, 'x', 'MANAGER', 'Max', 'Boss')", email("mgr"), "+94-" + suffix);
        manager = jdbc.queryForObject("SELECT id FROM managers WHERE email = ?", Long.class, email("mgr"));
    }

    @AfterEach
    void cleanUp(){
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/%'");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, other); // photos and decisions cascade
        jdbc.update("DELETE FROM managers WHERE id = ?", manager);
    }

    @Test
    void newPhotosAreAddedAfterTheOldOnesUpToTen() throws Exception {
        List<Long> first = add(2);
        List<Long> second = add(1);

        assertThat(ownIds()).containsExactly(first.get(0), first.get(1), second.get(0));

        long files = files();
        assertThatThrownBy(() -> images.addUserImages(owner, photos(8)))
            .isInstanceOfSatisfying(CodedException.class, e -> assertThat(e.getCode()).isEqualTo("PHOTO_LIMIT_REACHED"));
        assertThat(files()).as("nothing was stored").isEqualTo(files);

        // A rejected photo leaves room for another one.
        jdbc.update("UPDATE user_images SET moderation_status = 'REJECTED' WHERE id = ?", first.get(0));
        assertThat(add(8)).hasSize(8);
    }

    @Test
    void parallelUploadsCannotGoOverTheLimitTogether() throws Exception {
        add(8);
        long files = files();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++){
                results.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    try {
                        add(2);
                        return true;
                    } catch (CodedException full){
                        return false;
                    }
                }));
            }
            start.countDown();
            List<Boolean> added = List.of(results.get(0).get(30, TimeUnit.SECONDS), results.get(1).get(30, TimeUnit.SECONDS));
            assertThat(added).containsExactlyInAnyOrder(true, false);
        } finally {
            pool.shutdownNow();
        }
        assertThat(ownIds()).hasSize(10);
        assertThat(files()).as("the refused files are gone again").isEqualTo(files + 2);
    }

    @Test
    void oneOwnPhotoIsDeletedWithItsFile() throws Exception {
        List<Long> ids = add(2);
        String url = jdbc.queryForObject("SELECT image_url FROM user_images WHERE id = ?", String.class, ids.get(0));
        Path file = FOLDER.resolve(url.substring(MediaUrls.PREFIX.length()));
        assertThat(file).exists();

        mockMvc.perform(as(delete("/api/users/me/images/" + ids.get(0)), Role.USER, other)).andExpect(status().isNotFound());
        assertThat(ownIds()).hasSize(2);

        mockMvc.perform(as(delete("/api/users/me/images/" + ids.get(0)), Role.USER, owner)).andExpect(status().isNoContent());
        assertThat(ownIds()).containsExactly(ids.get(1));
        assertThat(file).as("deleted after commit").doesNotExist();
    }

    @Test
    void theOwnersOrderIsWhatEveryoneSees() throws Exception {
        List<Long> ids = new ArrayList<>(add(3));
        jdbc.update("UPDATE user_images SET moderation_status = 'APPROVED' WHERE user_id = ?", owner);
        Collections.reverse(ids);

        mockMvc.perform(as(put("/api/users/me/images/order").contentType(MediaType.APPLICATION_JSON).content("{\"imageIds\":" + ids + "}"), Role.USER, owner))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(ids.get(0)));
        for (String path : List.of("/api/users/" + owner + "/images")){
            mockMvc.perform(as(get(path), Role.USER, other)).andExpect(jsonPath("$[0].id").value(ids.get(0))).andExpect(jsonPath("$[2].id").value(ids.get(2)));
        }
        mockMvc.perform(as(get("/api/users/" + owner), Role.USER, other)).andExpect(jsonPath("$.images[0].id").value(ids.get(0)));

        // A missing, foreign or repeated id changes nothing.
        for (String order : List.of("[" + ids.get(0) + "]", "[" + ids.get(0) + "," + ids.get(1) + ",1]", "[" + ids.get(0) + "," + ids.get(0) + "," + ids.get(1) + "]")){
            mockMvc.perform(as(put("/api/users/me/images/order").contentType(MediaType.APPLICATION_JSON).content("{\"imageIds\":" + order + "}"), Role.USER, owner))
                .andExpect(status().isConflict());
        }
        assertThat(ownIds()).isEqualTo(ids);
    }

    @Test
    void aBanNeedsAReasonAndIsRecordedUntilItIsLifted() throws Exception {
        mockMvc.perform(as(put("/api/moderation/ban-user/" + owner).contentType(MediaType.APPLICATION_JSON).content("{}"), Role.MANAGER, manager))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.reason").exists());

        ban("SCAM");
        ban("SPAM"); // already banned: the first reason stays and nothing is recorded
        assertThat(jdbc.queryForObject("SELECT ban_reason FROM users WHERE id = ?", String.class, owner)).isEqualTo("SCAM");
        assertThat(jdbc.queryForObject("SELECT token_version FROM users WHERE id = ?", Integer.class, owner)).isEqualTo(1);

        mockMvc.perform(as(put("/api/moderation/approve-user/" + owner), Role.MANAGER, manager)).andExpect(status().isOk()).andExpect(jsonPath("$.banReason").doesNotExist());

        mockMvc.perform(as(get("/api/moderation/users/" + owner), Role.MANAGER, manager))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.member.banned").value(false))
            .andExpect(jsonPath("$.decisions.length()").value(2))
            .andExpect(jsonPath("$.decisions[0].decision").value("BAN_LIFTED"))
            .andExpect(jsonPath("$.decisions[1].decision").value("BANNED"))
            .andExpect(jsonPath("$.decisions[1].reason").value("SCAM"))
            .andExpect(jsonPath("$.decisions[1].reviewer.name").value("Max Boss"));
    }

    // ------------------------------------------------------------------ helpers

    private void ban(String reason) throws Exception {
        mockMvc.perform(as(put("/api/moderation/ban-user/" + owner).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + reason + "\"}"), Role.MANAGER, manager))
            .andExpect(status().isOk()).andExpect(jsonPath("$.banReason").value("SCAM"));
    }

    private List<Long> add(int count) throws Exception {
        return images.addUserImages(owner, photos(count)).getAccepted().stream().map(ImageDTO::getId).toList();
    }

    private List<Long> ownIds(){
        return images.findOwnImages(owner).stream().map(ImageDTO::getId).toList();
    }

    private static long files() throws Exception {
        try (var list = Files.list(FOLDER)){
            return list.count();
        }
    }

    private static List<MultipartFile> photos(int count) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", out);
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < count; i++){
            files.add(new MockMultipartFile("images", "p" + i + ".png", "image/png", out.toByteArray()));
        }
        return files;
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, Role role, long id){
        String address = jdbc.queryForObject("SELECT email FROM " + (role == Role.USER ? "users" : "managers") + " WHERE id = ?", String.class, id);
        return request.header("Authorization", "Bearer " + jwtUtil.generateJwtToken(new CustomUserDetails(id, address, "x", role, false, 0)));
    }

    private String email(String name){
        return "ownphotos-" + name + "-" + suffix + "@example.test";
    }

    private long insertUser(String name){
        jdbc.update("INSERT INTO users (birth_date, username, email, password, first_name, approved, banned, role, location_point) "
            + "VALUES ('1990-05-17', ?, ?, 'x', ?, b'1', b'0', 'USER', ST_SRID(POINT(29, 41), 4326))", "ownphotos_" + name + "_" + suffix, email(name), name);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email(name));
    }
}
