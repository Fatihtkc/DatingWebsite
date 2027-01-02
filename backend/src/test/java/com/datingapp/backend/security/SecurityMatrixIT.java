package com.datingapp.backend.security;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 10: the security matrix. Every HTTP endpoint the application serves is called, through the real filter
 * chain with real access tokens, by: nobody, member A, member B (A's match), member C (a stranger), a moderator
 * and a manager whose ids EQUAL A's id (ids repeat across the three account tables). Expected:
 *  - anonymous: 401 UNAUTHORIZED, except on public endpoints;
 *  - a role the endpoint does not admit, or a member acting on someone else's resource: 403 ACCESS_DENIED
 *    (or 404 where the API hides the resource, like another pair's conversation);
 *  - an admitted actor: never 401/403 and never 5xx.
 * Requests are always valid (body, parameters), because Spring validates them before @PreAuthorize runs; targets
 * are chosen so admitted calls are harmless (unknown ids, wrong current passwords). Every row gets fresh accounts.
 * An endpoint without a row fails {@link #everyEndpointHasARow()}.
 */
@MySqlIntegrationTest
@AutoConfigureMockMvc
class SecurityMatrixIT {

    enum Actor { ANONYMOUS, MEMBER_A, MEMBER_B, MEMBER_C, MODERATOR, MANAGER }
    enum Expect { ALLOWED, DENIED, NOT_FOUND, SKIP }

    private static final Set<Actor> MEMBERS = Set.of(Actor.MEMBER_A, Actor.MEMBER_B, Actor.MEMBER_C);
    private static final long NONE = 999_999_999L;
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping mappings;

    private final List<Long> createdUsers = new ArrayList<>();
    private final List<Long> createdStaff = new ArrayList<>();

    // ---------------------------------------------------------------- the matrix

    private static List<Row> rows(){
        List<Row> rows = new ArrayList<>();
        String strongPassword = "\"newPassword\":\"NewPassword1234\"";

        // Public
        rows.add(row("POST", "/api/auth/login").json("{}").open());
        rows.add(row("POST", "/api/auth/login/setup").json("{}").open());
        rows.add(row("POST", "/api/auth/appeal").json("{}").open());
        rows.add(row("POST", "/api/auth/login/verify").json("{}").open());
        rows.add(row("POST", "/api/auth/refresh").open());
        rows.add(row("POST", "/api/auth/logout").open());
        // S9: bodies, not query strings (an empty body is a 400 for everyone, which the matrix accepts as "admitted").
        rows.add(row("POST", "/api/auth/send-verification").json("{}").open());
        rows.add(row("POST", "/api/auth/verify").json("{}").open());
        rows.add(row("POST", "/api/auth/forgot-password").json("{\"email\":\"matrix-nobody@example.test\"}").open());
        rows.add(row("POST", "/api/auth/validate").json("{\"token\":\"not-a-token\",\"type\":\"PASSWORD_RESET\"}").open());
        rows.add(row("POST", "/api/auth/reset-password").json("{}").open());
        rows.add(row("POST", "/api/users/check-user").json("{\"email\":\"matrix-free@example.test\",\"username\":\"matrix_free\"}").open());
        rows.add(row("POST", "/api/users/signup").json("{}").open());
        rows.add(row("GET", "/uploads/{fileName}", "/uploads/00000000-0000-4000-8000-000000000000.jpg").open());

        // Member endpoints
        rows.add(row("GET", "/api/users/profile").members());
        rows.add(row("GET", "/api/users/profiles").members());
        rows.add(row("GET", "/api/discover").members());
        rows.add(row("POST", "/api/discover/{userId}/pass", "/api/discover/{B}/pass").members());
        rows.add(row("DELETE", "/api/discover/{userId}/pass", "/api/discover/{B}/pass").members());
        rows.add(row("PUT", "/api/users/me/password").json("{\"oldPassword\":\"WrongPassword1\"," + strongPassword + "}").members());
        rows.add(row("PUT", "/api/users/me/location").json("{\"latitude\":41.0,\"longitude\":29.0}").members());
        rows.add(row("PUT", "/api/users/profile/{id}", "/api/users/profile/{A}")
            .json("{\"username\":\"{A_USERNAME}\",\"firstName\":\"Ann\",\"lastName\":\"Matrix\"}")
            .only(Actor.MEMBER_A));
        rows.add(row("DELETE", "/api/users/{id}", "/api/users/{A}").json("{\"password\":\"WrongPassword1\"}").only(Actor.MEMBER_A));
        rows.add(row("GET", "/api/users/me/images").members());
        rows.add(row("GET", "/api/users/me/verification").members());
        rows.add(row("POST", "/api/users/me/export").json("{\"password\":\"WrongPassword1\"}").members());
        rows.add(row("POST", "/api/users/me/verification").members());
        rows.add(row("POST", "/api/users/me/verification/selfie").files("image", "not-an-image.jpg").members());
        rows.add(row("POST", "/api/users/me/images").files("images", "not-an-image.jpg").members());
        rows.add(row("DELETE", "/api/users/me/images/{imageId}", "/api/users/me/images/{NONE}").members());
        rows.add(row("PUT", "/api/users/me/images/order").json("{\"imageIds\":[{NONE}]}").members());
        rows.add(row("GET", "/api/likes/mylikes").members());
        rows.add(row("POST", "/api/likes/users/{likedId}/like", "/api/likes/users/{NONE}/like").members());
        rows.add(row("DELETE", "/api/likes/{id}", "/api/likes/{LIKE_AB}").only(Actor.MEMBER_A));
        rows.add(row("GET", "/api/matches").members());
        rows.add(row("POST", "/api/matches", "/api/matches?user2Id={NONE}").members());
        rows.add(row("GET", "/api/matches/with/{otherUserId}", "/api/matches/with/{B}").members());
        rows.add(row("DELETE", "/api/matches/{matchId}", "/api/matches/{MATCH}").only(Actor.MEMBER_A).expect(Actor.MEMBER_B, Expect.SKIP));
        rows.add(row("POST", "/api/conversations/{userId}", "/api/conversations/{B}").members());
        rows.add(row("GET", "/api/conversations").members());
        rows.add(row("GET", "/api/conversations/unread-count").members());
        rows.add(row("PUT", "/api/conversations/{conversationId}/read", "/api/conversations/{CONV}/read").only(Actor.MEMBER_A, Actor.MEMBER_B)
            .expect(Actor.MEMBER_C, Expect.NOT_FOUND));
        // An admitted member passes every rule and then fails on the file (400): nothing is stored.
        rows.add(row("POST", "/api/conversations/{conversationId}/images", "/api/conversations/{CONV}/images").files("image", "not-an-image.jpg")
            .only(Actor.MEMBER_A, Actor.MEMBER_B).expect(Actor.MEMBER_C, Expect.NOT_FOUND));
        rows.add(row("GET", "/api/messages/{conversationId}", "/api/messages/{CONV}").only(Actor.MEMBER_A, Actor.MEMBER_B)
            .expect(Actor.MEMBER_C, Expect.NOT_FOUND));
        // V15: a message id nobody has; members are admitted (and get 404), staff are refused.
        rows.add(row("PUT", "/api/messages/{messageId}", "/api/messages/{NONE}").json("{\"content\":\"edited\"}").members());
        rows.add(row("DELETE", "/api/messages/{messageId}", "/api/messages/{NONE}").members());
        rows.add(row("POST", "/api/blocks").json("{\"blockedUserId\":{NONE}}").members());
        rows.add(row("DELETE", "/api/blocks/{blockedUserId}", "/api/blocks/{NONE}").members());
        rows.add(row("GET", "/api/blocks").members());
        rows.add(row("GET", "/api/notifications").members());
        rows.add(row("GET", "/api/notifications/unread-count").members());
        rows.add(row("PUT", "/api/notifications/mark-all-read").members());
        rows.add(row("PUT", "/api/notifications/fcm-token").json("{\"token\":\"matrix-device\"}").members());
        rows.add(row("DELETE", "/api/notifications/fcm-token").json("{\"token\":\"matrix-device\"}").members());
        // V13: Firebase is off in the test profile, so an admitted member gets 503 PUSH_UNAVAILABLE here; the matrix
        // checks only who is refused. The admitted path (code by push, then the binding) is PushDevicesIT's.
        rows.add(row("POST", "/api/notifications/fcm-token/challenge").json("{\"token\":\"matrix-device\"}").members()
            .expect(Actor.MEMBER_A, Expect.SKIP).expect(Actor.MEMBER_B, Expect.SKIP).expect(Actor.MEMBER_C, Expect.SKIP));
        rows.add(row("GET", "/api/notifications/settings").members());
        rows.add(row("PUT", "/api/notifications/settings")
            .json("{\"matchNotificationsEnabled\":true,\"messageNotificationsEnabled\":true,\"likeNotificationsEnabled\":true}").members());
        rows.add(row("POST", "/api/complaints").part("data", "{\"complainedId\":{NONE},\"reason\":\"Matrix test complaint\"}").members());
        // V14: the two members pass and get 404 for a message that does not exist; a stranger gets 404 for the conversation.
        rows.add(row("POST", "/api/complaints/chat-photo").json("{\"conversationId\":{CONV},\"messageId\":{NONE}}")
            .only(Actor.MEMBER_A, Actor.MEMBER_B).expect(Actor.MEMBER_C, Expect.NOT_FOUND));

        // Two-step verification: an admitted caller passes the rule and is refused for the wrong code.
        rows.add(row("POST", "/api/two-factor/setup").members());
        rows.add(row("POST", "/api/two-factor/enable").json("{\"code\":\"000000\"}").members());
        rows.add(row("POST", "/api/two-factor/disable").json("{\"password\":\"WrongPassword1\",\"code\":\"000000\"}").members());

        // Everyone signed in
        rows.add(row("GET", "/api/two-factor").signedIn());
        rows.add(row("POST", "/api/two-factor/recovery-codes").json("{}").signedIn());
        rows.add(row("GET", "/api/users/{id}", "/api/users/{B}").signedIn());
        rows.add(row("GET", "/api/users/{userId}/images", "/api/users/{B}/images").signedIn());

        // Staff
        rows.add(row("GET", "/api/users/allprofiles").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/complaints").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/complaints/{id}", "/api/complaints/{NONE}").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("DELETE", "/api/complaints/{id}", "/api/complaints/{NONE}").allow(Actor.MODERATOR));
        rows.add(row("PUT", "/api/complaints/{id}/resolve", "/api/complaints/{NONE}/resolve").json("{\"resolution\":\"NO_VIOLATION\"}").allow(Actor.MODERATOR));
        rows.add(row("GET", "/api/moderation/pending-users").allow(Actor.MODERATOR));
        rows.add(row("PUT", "/api/moderation/approve-user/{userId}", "/api/moderation/approve-user/{NONE}").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("PUT", "/api/moderation/ban-user/{userId}", "/api/moderation/ban-user/{NONE}").json("{\"reason\":\"SPAM\"}").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/moderation/users/{userId}", "/api/moderation/users/{NONE}").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/moderation/pending-images").allow(Actor.MODERATOR, Actor.MANAGER));
        // V14 (2026-12-21): photo decisions are for moderators only; managers see the queue and the history.
        rows.add(row("PUT", "/api/moderation/images/{imageId}/approve", "/api/moderation/images/{NONE}/approve")
            .allow(Actor.MODERATOR));
        rows.add(row("PUT", "/api/moderation/images/{imageId}/reject", "/api/moderation/images/{NONE}/reject").json("{\"reason\":\"NUDITY\"}")
            .allow(Actor.MODERATOR));
        rows.add(row("GET", "/api/moderation/verifications").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("PUT", "/api/moderation/verifications/{verificationId}/approve", "/api/moderation/verifications/{NONE}/approve").allow(Actor.MODERATOR));
        rows.add(row("PUT", "/api/moderation/verifications/{verificationId}/reject", "/api/moderation/verifications/{NONE}/reject").json("{\"reason\":\"WRONG_POSE\"}")
            .allow(Actor.MODERATOR));
        rows.add(row("GET", "/api/moderation/image-reviews").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("DELETE", "/api/admin/two-factor/{accountType}/{id}", "/api/admin/two-factor/USER/{NONE}").allow(Actor.MANAGER));
        rows.add(row("GET", "/api/stats").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/stats/activity").allow(Actor.MANAGER));
        rows.add(row("GET", "/api/stats/team").allow(Actor.MANAGER));
        rows.add(row("GET", "/api/moderation/appeals").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("PUT", "/api/moderation/appeals/{appealId}/accept", "/api/moderation/appeals/{NONE}/accept").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("PUT", "/api/moderation/appeals/{appealId}/reject", "/api/moderation/appeals/{NONE}/reject").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/admin/staff-actions").allow(Actor.MANAGER));
        rows.add(row("GET", "/api/admin/users/search", "/api/admin/users/search?name=matrix").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/admin/moderators/{id}", "/api/admin/moderators/{MOD}").allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("PUT", "/api/admin/me/password").json("{\"oldPassword\":\"WrongPassword1\"," + strongPassword + "}")
            .allow(Actor.MODERATOR, Actor.MANAGER));
        rows.add(row("GET", "/api/admin/moderators").allow(Actor.MANAGER));
        rows.add(row("POST", "/api/admin/moderators").part("data", staffBody("hire-mod")).allow(Actor.MANAGER));
        rows.add(row("PUT", "/api/admin/moderators/{id}", "/api/admin/moderators/{NONE}").part("data", staffBody("upd-mod")).allow(Actor.MANAGER));
        rows.add(row("DELETE", "/api/admin/moderators/{id}", "/api/admin/moderators/{NONE}").allow(Actor.MANAGER));
        rows.add(row("GET", "/api/admin/managers").allow(Actor.MANAGER));
        rows.add(row("GET", "/api/admin/managers/{id}", "/api/admin/managers/{MGR}").allow(Actor.MANAGER));
        rows.add(row("POST", "/api/admin/managers").part("data", staffBody("hire-mgr")).allow(Actor.MANAGER));
        rows.add(row("PUT", "/api/admin/managers/{id}", "/api/admin/managers/{NONE}").part("data", staffBody("upd-mgr")).allow(Actor.MANAGER));
        rows.add(row("DELETE", "/api/admin/managers/{id}", "/api/admin/managers/{NONE}").allow(Actor.MANAGER));
        // A manager cannot fire themselves.
        rows.add(row("DELETE", "/api/admin/managers/{id}", "/api/admin/managers/{MGR}").allow().expect(Actor.MANAGER, Expect.DENIED));
        return rows;
    }

    private static String staffBody(String kind){
        return "{\"firstName\":\"Matrix\",\"lastName\":\"Staff\",\"email\":\"matrix-" + kind + "-{SUFFIX}@example.test\","
            + "\"phone\":\"+90555{PHONE}\",\"password\":\"Password12345\"}";
    }

    // ---------------------------------------------------------------- tests

    @Test
    void everyEndpointHasARow(){
        Set<String> served = new TreeSet<>();
        for(Map.Entry<RequestMappingInfo, HandlerMethod> entry : mappings.getHandlerMethods().entrySet()){
            if(!entry.getValue().getBeanType().getPackageName().equals("com.datingapp.backend.controller")){
                continue;
            }
            for(var method : entry.getKey().getMethodsCondition().getMethods()){
                for(String pattern : entry.getKey().getPatternValues()){
                    served.add(method.name() + " " + pattern);
                }
            }
        }
        Set<String> covered = new TreeSet<>();
        rows().forEach(row -> covered.add(row.method + " " + row.pattern));

        assertThat(covered).as("matrix rows").containsExactlyInAnyOrderElementsOf(served);
    }

    @Test
    void everyActorGetsExactlyWhatItsRoleAndOwnershipAllow() throws Exception {
        List<String> failures = new ArrayList<>();
        for(Row row : rows()){
            Fixture fixture = createFixture();
            try{
                for(Actor actor : row.order()){
                    Expect expected = row.expected(actor);
                    if(expected == Expect.SKIP){
                        continue;
                    }
                    MockHttpServletResponse response = perform(row, fixture, actor);
                    String problem = check(actor, expected, response);
                    if(problem != null){
                        failures.add(row.method + " " + fixture.resolve(row.path) + " as " + actor + ": " + problem);
                    }
                }
            } finally {
                removeFixture(fixture);
            }
        }
        assertThat(failures).as("matrix violations").isEmpty();
    }

    private static String check(Actor actor, Expect expected, MockHttpServletResponse response) throws Exception {
        int status = response.getStatus();
        String code = code(response.getContentAsString(StandardCharsets.UTF_8));
        if(actor == Actor.ANONYMOUS && expected != Expect.ALLOWED){
            return status == 401 && "UNAUTHORIZED".equals(code) ? null : "expected 401 UNAUTHORIZED, got " + status + " " + code;
        }
        return switch(expected){
            case DENIED -> status == 403 && "ACCESS_DENIED".equals(code) ? null : "expected 403 ACCESS_DENIED, got " + status + " " + code;
            case NOT_FOUND -> status == 404 ? null : "expected 404, got " + status + " " + code;
            case ALLOWED -> (status == 401 && "UNAUTHORIZED".equals(code)) || status == 403 || status >= 500
                ? "expected to be admitted, got " + status + " " + code : null;
            case SKIP -> null;
        };
    }

    private MockHttpServletResponse perform(Row row, Fixture fixture, Actor actor) throws Exception {
        String path = fixture.resolve(row.path);
        AbstractMockHttpServletRequestBuilder<?> request;
        if(!row.parts.isEmpty()){
            MockMultipartHttpServletRequestBuilder multipartRequest = multipart(HttpMethod.valueOf(row.method), path);
            row.parts.forEach((name, part) -> multipartRequest.file(part.contentType.equals(JSON)
                ? new MockMultipartFile(name, "", JSON, fixture.resolve(part.content).getBytes(StandardCharsets.UTF_8))
                : new MockMultipartFile(name, part.content, part.contentType, "plain text".getBytes(StandardCharsets.UTF_8))));
            request = multipartRequest;
        } else {
            request = request(HttpMethod.valueOf(row.method), path);
            if(row.json != null){
                request.contentType(MediaType.APPLICATION_JSON).content(fixture.resolve(row.json));
            }
        }
        String token = fixture.tokens.get(actor);
        if(token != null){
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request).andReturn().getResponse();
    }

    private static String code(String body){
        Matcher matcher = Pattern.compile("\"code\"\\s*:\\s*\"([A-Z_]+)\"").matcher(body);
        return matcher.find() ? matcher.group(1) : "";
    }

    // ---------------------------------------------------------------- fixtures

    private final class Fixture {
        final Map<Actor, String> tokens = new EnumMap<>(Actor.class);
        final Map<String, String> values = new LinkedHashMap<>();

        String resolve(String template){
            String result = template;
            for(Map.Entry<String, String> value : values.entrySet()){
                result = result.replace("{" + value.getKey() + "}", value.getValue());
            }
            return result;
        }
    }

    private Fixture createFixture(){
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        long a = insertUser("a", suffix);
        long b = insertUser("b", suffix);
        long c = insertUser("c", suffix);
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, NOW(6)), (?, ?, NOW(6))", a, b, b, a);
        long likeAb = jdbc.queryForObject("SELECT id FROM user_likes WHERE liker_id = ? AND liked_id = ?", Long.class, a, b);
        long match = insert("INSERT INTO matches (user1_id, user2_id, matched_at) VALUES (?, ?, NOW(6))", Math.min(a, b), Math.max(a, b));
        long conversation = insert("INSERT INTO conversations (user1_id, user2_id, created_at, user1has_unread, user2has_unread) "
            + "VALUES (?, ?, NOW(6), b'0', b'0')", Math.min(a, b), Math.max(a, b));
        jdbc.update("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES (?, ?, 'hi', NOW(6), b'0', b'0')",
            conversation, b);

        // Staff accounts with the SAME numeric id as member A.
        String modEmail = "matrix-mod-" + suffix + "@example.test";
        String mgrEmail = "matrix-mgr-" + suffix + "@example.test";
        jdbc.update("INSERT INTO moderators (id, email, phone, password, role) VALUES (?, ?, ?, 'x', 'MODERATOR')", a, modEmail, "+91" + suffix);
        jdbc.update("INSERT INTO managers (id, email, phone, password, role) VALUES (?, ?, ?, 'x', 'MANAGER')", a, mgrEmail, "+92" + suffix);
        createdStaff.add(a);

        Fixture fixture = new Fixture();
        fixture.tokens.put(Actor.MEMBER_A, token(a, email("a", suffix), Role.USER));
        fixture.tokens.put(Actor.MEMBER_B, token(b, email("b", suffix), Role.USER));
        fixture.tokens.put(Actor.MEMBER_C, token(c, email("c", suffix), Role.USER));
        fixture.tokens.put(Actor.MODERATOR, token(a, modEmail, Role.MODERATOR));
        fixture.tokens.put(Actor.MANAGER, token(a, mgrEmail, Role.MANAGER));
        fixture.values.put("A_USERNAME", "matrix_a_" + suffix);
        fixture.values.put("A", String.valueOf(a));
        fixture.values.put("B", String.valueOf(b));
        fixture.values.put("NONE", String.valueOf(NONE));
        fixture.values.put("MOD", String.valueOf(a));
        fixture.values.put("MGR", String.valueOf(a));
        fixture.values.put("LIKE_AB", String.valueOf(likeAb));
        fixture.values.put("MATCH", String.valueOf(match));
        fixture.values.put("CONV", String.valueOf(conversation));
        fixture.values.put("SUFFIX", suffix);
        fixture.values.put("PHONE", String.format("%07d", Math.abs(suffix.hashCode()) % 10_000_000));
        return fixture;
    }

    private void removeFixture(Fixture fixture){
        jdbc.update("DELETE FROM refresh_tokens WHERE subject LIKE 'matrix-%'");
        jdbc.update("DELETE FROM account_emails WHERE email LIKE 'matrix-%'");
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/%'");
        for(Long id : createdUsers){
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM moderators WHERE email LIKE 'matrix-%'");
        jdbc.update("DELETE FROM managers WHERE email LIKE 'matrix-%'");
        createdUsers.clear();
        createdStaff.clear();
    }

    @AfterEach
    void cleanUp(){
        removeFixture(null);
    }

    private String token(long id, String email, Role role){
        return jwtUtil.generateJwtToken(new CustomUserDetails(id, email, "x", role, false, 0));
    }

    private static String email(String who, String suffix){
        return "matrix-" + who + "-" + suffix + "@example.test";
    }

    private long insertUser(String who, String suffix){
        long id = insert("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, "
                + "role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'x', 'Matrix', 'Member', b'1', b'0', 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            "matrix_" + who + "_" + suffix, email(who, suffix));
        createdUsers.add(id);
        return id;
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

    // ---------------------------------------------------------------- row builder

    private record Part(String content, String contentType){}

    private static Row row(String method, String pattern){
        return new Row(method, pattern, pattern);
    }

    private static Row row(String method, String pattern, String path){
        return new Row(method, pattern, path);
    }

    private static final class Row {
        final String method;
        final String pattern;
        final String path;
        String json;
        final Map<String, Part> parts = new LinkedHashMap<>();
        final Map<Actor, Expect> expectations = new EnumMap<>(Actor.class);
        boolean open;

        Row(String method, String pattern, String path){
            this.method = method;
            this.pattern = pattern;
            this.path = path;
        }

        Row json(String body){ this.json = body; return this; }
        Row part(String name, String jsonContent){ parts.put(name, new Part(jsonContent, JSON)); return this; }
        Row files(String name, String fileName){ parts.put(name, new Part(fileName, MediaType.IMAGE_JPEG_VALUE)); return this; }

        /** Public: everyone, signed in or not, is admitted. */
        Row open(){ this.open = true; return this; }

        /** Admitted: exactly these actors; every other signed-in actor is denied. */
        Row allow(Actor... actors){
            for(Actor actor : Actor.values()){
                if(actor != Actor.ANONYMOUS){
                    expectations.put(actor, Expect.DENIED);
                }
            }
            for(Actor actor : actors){
                expectations.put(actor, Expect.ALLOWED);
            }
            return this;
        }

        Row members(){ return allow(MEMBERS.toArray(Actor[]::new)); }
        Row only(Actor... actors){ return allow(actors); }
        Row signedIn(){ return allow(Actor.MEMBER_A, Actor.MEMBER_B, Actor.MEMBER_C, Actor.MODERATOR, Actor.MANAGER); }
        Row expect(Actor actor, Expect expect){ expectations.put(actor, expect); return this; }

        Expect expected(Actor actor){
            if(open){
                return Expect.ALLOWED;
            }
            return actor == Actor.ANONYMOUS ? Expect.DENIED : expectations.getOrDefault(actor, Expect.DENIED);
        }

        /** Refusals first, so an admitted call that changes something cannot hide a refusal that should have stopped it. */
        List<Actor> order(){
            List<Actor> order = new ArrayList<>();
            for(Actor actor : Actor.values()){
                if(expected(actor) != Expect.ALLOWED){
                    order.add(actor);
                }
            }
            for(Actor actor : Actor.values()){
                if(expected(actor) == Expect.ALLOWED){
                    order.add(actor);
                }
            }
            return order;
        }
    }
}
