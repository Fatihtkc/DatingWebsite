package com.datingapp.backend.service;

import com.datingapp.backend.security.Totp;
import com.datingapp.backend.support.MySqlIntegrationTest;
import jakarta.servlet.http.Cookie;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Two-step verification and the login rules against guessing (V16), over HTTP with real cookies and a real database. */
@MySqlIntegrationTest
@AutoConfigureMockMvc
class LoginStepsIT {

    private static final String PASSWORD = "Password12345";
    private static final String MEMBER = "steps-member@soulm.test";
    private static final String MODERATOR = "steps-moderator@soulm.test";
    private static final String MANAGER = "steps-manager@soulm.test";
    private static final AtomicInteger ADDRESS = new AtomicInteger();

    private record Answer(int status, JsonNode body, Cookie device){
        String text(String field){
            return body.path(field).asString("");
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private PasswordEncoder encoder;
    @MockitoBean private JavaMailSender mail;

    private long memberId;
    private long moderatorId;

    @BeforeEach
    void accounts(){
        cleanUp();
        String hash = encoder.encode(PASSWORD);
        jdbc.update("""
            INSERT INTO users (username, email, password, birth_date, approved, banned, role, location_point)
            VALUES ('steps_member', ?, ?, '1990-01-01', b'1', b'0', 'USER', ST_SRID(POINT(28.97, 41.00), 4326))
            """, MEMBER, hash);
        jdbc.update("INSERT INTO moderators (email, phone, password, role) VALUES (?, 'steps-1', ?, 'MODERATOR')", MODERATOR, hash);
        jdbc.update("INSERT INTO managers (email, phone, password, role) VALUES (?, 'steps-2', ?, 'MANAGER')", MANAGER, hash);
        memberId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, MEMBER);
        moderatorId = jdbc.queryForObject("SELECT id FROM moderators WHERE email = ?", Long.class, MODERATOR);
    }

    @AfterEach
    void cleanUp(){
        for (String table : new String[]{"two_factor", "two_factor_recovery_codes", "login_challenges", "known_devices", "refresh_tokens"}){
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("DELETE FROM login_attempts");
        jdbc.update("DELETE FROM users WHERE email = ?", MEMBER);
        jdbc.update("DELETE FROM moderators WHERE email = ?", MODERATOR);
        jdbc.update("DELETE FROM managers WHERE email = ?", MANAGER);
    }

    @Test
    void staffSetUpTwoStepVerificationBeforeTheyGetInAndNeedItFromThenOn() throws Exception {
        Answer first = login(MODERATOR, PASSWORD, null);
        assertThat(first.text("step")).isEqualTo("TOTP_SETUP");
        assertThat(first.body().has("token")).isFalse();

        String secret = setup(first).text("secret");
        assertThat(verify(first, "000000").text("code")).isEqualTo("INVALID_CODE");
        String code = code(secret);
        Answer signedIn = verify(first, code);
        assertThat(signedIn.text("token")).isNotBlank();
        assertThat(signedIn.body().path("recoveryCodes")).hasSize(10);
        assertThat(verify(first, code).text("code")).as("a challenge works once").isEqualTo("LOGIN_EXPIRED");

        // The password alone is not enough any more, not even in the same browser, and no code works twice.
        Answer second = login(MODERATOR, PASSWORD, signedIn.device());
        assertThat(second.text("step")).isEqualTo("TOTP");
        assertThat(setup(second).text("code")).as("the key cannot be replaced with the password").isEqualTo("LOGIN_EXPIRED");
        assertThat(verify(second, code).text("code")).isEqualTo("INVALID_CODE");
        String recovery = signedIn.body().path("recoveryCodes").get(0).asString();
        assertThat(verify(second, recovery.toLowerCase()).text("token")).isNotBlank();

        Answer third = login(MODERATOR, PASSWORD, null);
        assertThat(verify(third, recovery).text("code")).as("a recovery code works once").isEqualTo("INVALID_CODE");

        String secretColumn = jdbc.queryForObject("SELECT secret FROM two_factor", String.class);
        assertThat(secretColumn).doesNotContain(secret);
    }

    @Test
    void theLanguageOfTheBrowserIsKeptAtLoginForEmailsAndPush() throws Exception {
        for (String[] expected : new String[][]{{"tr-TR,tr;q=0.9,en;q=0.8", "tr"}, {"de", "de"}, {"ja", "en"}}){
            mockMvc.perform(post("/api/auth/login").header("Accept-Language", expected[0]).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + MEMBER + "\",\"password\":\"" + PASSWORD + "\"}"));
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(
                jdbc.queryForObject("SELECT language FROM users WHERE id = ?", String.class, memberId)).isEqualTo(expected[1]));
        }
    }

    @Test
    void fiveWrongCodesCloseTheLoginAndTenStopTheAccountForAWhile() throws Exception {
        Answer challenge = login(MODERATOR, PASSWORD, null);
        setup(challenge);
        for (int i = 0; i < 5; i++){
            assertThat(verify(challenge, "000000").status()).isEqualTo(400);
        }
        assertThat(verify(challenge, "000000").text("code")).isEqualTo("LOGIN_EXPIRED");

        Answer another = login(MODERATOR, PASSWORD, null);
        for (int i = 0; i < 5; i++){
            verify(another, "000000");
        }
        Answer third = login(MODERATOR, PASSWORD, null);
        assertThat(verify(third, "000000").status()).isEqualTo(429);
    }

    @Test
    void aMemberTurnsItOnAndOffAndAManagerCanResetIt() throws Exception {
        String token = login(MEMBER, PASSWORD, null).text("token");
        String secret = call(post("/api/two-factor/setup"), token, null).text("secret");
        assertThat(login(MEMBER, PASSWORD, null).text("token")).as("not confirmed yet").isNotBlank();

        Answer on = call(post("/api/two-factor/enable"), token, "{\"code\":\"" + code(secret) + "\"}");
        assertThat(on.body().path("recoveryCodes")).hasSize(10);
        Answer status = call(get("/api/two-factor"), token, null);
        assertThat(status.body().path("enabled").asBoolean()).isTrue();
        assertThat(status.body().path("recoveryCodesLeft").asInt()).isEqualTo(10);
        assertThat(login(MEMBER, PASSWORD, null).text("step")).isEqualTo("TOTP");
        assertThat(call(post("/api/two-factor/setup"), token, null).text("code")).isEqualTo("TWO_FACTOR_ALREADY_ON");

        String recovery = on.body().path("recoveryCodes").get(1).asString();
        assertThat(call(post("/api/two-factor/disable"), token, "{\"password\":\"wrong\",\"code\":\"" + recovery + "\"}").text("code")).isEqualTo("INVALID_PASSWORD");
        assertThat(call(post("/api/two-factor/disable"), token, "{\"password\":\"" + PASSWORD + "\",\"code\":\"" + recovery + "\"}").status()).isEqualTo(204);
        assertThat(login(MEMBER, PASSWORD, null).text("token")).isNotBlank();

        // Lost phone and codes: a manager resets it. Nobody resets their own.
        secret = call(post("/api/two-factor/setup"), token, null).text("secret");
        call(post("/api/two-factor/enable"), token, "{\"code\":\"" + code(secret) + "\"}");
        Answer challenge = login(MANAGER, PASSWORD, null);
        Answer manager = verify(challenge, code(setup(challenge).text("secret")));
        assertThat(call(delete("/api/admin/two-factor/USER/" + memberId), manager.text("token"), null).status()).isEqualTo(204);
        assertThat(login(MEMBER, PASSWORD, null).text("token")).isNotBlank();
        assertThat(call(delete("/api/admin/two-factor/MANAGER/" + manager.body().path("id").asLong()), manager.text("token"), null).status()).isEqualTo(400);
        assertThat(call(delete("/api/admin/two-factor/MODERATOR/" + moderatorId), token, null).status()).isEqualTo(403);
    }

    @Test
    void guessingFromElsewhereLocksNobodyOut() throws Exception {
        Cookie ownBrowser = login(MEMBER, PASSWORD, null).device();

        // Five attackers at different addresses, five guesses each: each one is stopped, the account is not.
        for (int attacker = 0; attacker < 5; attacker++){
            String address = "198.18.7." + attacker;
            for (int guess = 0; guess < 5; guess++){
                assertThat(loginFrom(address, MEMBER, "wrong-" + guess, null).status()).isEqualTo(401);
            }
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM login_attempts WHERE identifier = ?", Integer.class, MEMBER)).isGreaterThanOrEqualTo(25);

        assertThat(login(MEMBER, PASSWORD, ownBrowser).text("token")).as("the owner's browser").isNotBlank();

        Answer newBrowser = login(MEMBER, PASSWORD, null);
        assertThat(newBrowser.text("step")).isEqualTo("EMAIL_CODE");
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        org.mockito.Mockito.verify(mail).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly(MEMBER);
        String code = sent.getValue().getText().replaceAll("(?s).*code is: (\\d{6}).*", "$1");
        assertThat(verify(newBrowser, code).text("token")).isNotBlank();
    }

    @Test
    void aBanOrANewPasswordClosesAnOpenLogin() throws Exception {
        Answer challenge = login(MODERATOR, PASSWORD, null);
        String secret = setup(challenge).text("secret");
        jdbc.update("UPDATE moderators SET token_version = token_version + 1 WHERE id = ?", moderatorId);
        assertThat(verify(challenge, code(secret)).text("code")).isEqualTo("LOGIN_EXPIRED");
    }

    private static String code(String secret){
        return Totp.code(secret, Instant.now().getEpochSecond() / 30);
    }

    private Answer login(String email, String password, Cookie device) throws Exception {
        return loginFrom("198.18.0." + ADDRESS.incrementAndGet(), email, password, device); // not the rate limit's business
    }

    private Answer loginFrom(String address, String email, String password, Cookie device) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/auth/login").with(r -> { r.setRemoteAddr(address); return r; });
        if (device != null){
            request.cookie(device);
        }
        return call(request, null, "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    private Answer setup(Answer challenge) throws Exception {
        return call(step("setup"), null, "{\"challenge\":\"" + challenge.text("challenge") + "\"}");
    }

    private Answer verify(Answer challenge, String code) throws Exception {
        return call(step("verify"), null, "{\"challenge\":\"" + challenge.text("challenge") + "\",\"code\":\"" + code + "\"}");
    }

    private static MockHttpServletRequestBuilder step(String name){
        String address = "198.18.1." + ADDRESS.incrementAndGet();
        return post("/api/auth/login/" + name).with(r -> { r.setRemoteAddr(address); return r; });
    }

    private Answer call(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        if (token != null){
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null){
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var response = mockMvc.perform(request).andReturn().getResponse();
        String text = response.getContentAsString();
        return new Answer(response.getStatus(), json.readTree(text.isEmpty() ? "{}" : text), response.getCookie("soulm_device"));
    }
}
