package com.datingapp.backend.config;

import com.datingapp.backend.security.ratelimit.RateLimitRule;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 6b (root issue S7): every rate-limit rule must fire on a request that a real controller method serves.
 * The likes rule used to match "POST /api/likes", a path no controller has, so it never fired. Uses the real
 * application's request mappings; adding a rule without a sample here fails the test.
 */
@MySqlIntegrationTest
class RateLimitRulePathsIT {

    private record Sample(String method, String path, String contentType){}

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String MULTIPART = MediaType.MULTIPART_FORM_DATA_VALUE;

    /** One or more real requests per rule name. */
    private static final Map<String, List<Sample>> SAMPLES = Map.ofEntries(
        Map.entry("login", List.of(new Sample("POST", "/api/auth/login", JSON))),
        Map.entry("login-verify", List.of(new Sample("POST", "/api/auth/login/verify", JSON), new Sample("POST", "/api/auth/login/setup", JSON))),
        Map.entry("two-factor", List.of(
            new Sample("POST", "/api/two-factor/setup", null),
            new Sample("POST", "/api/two-factor/enable", JSON),
            new Sample("POST", "/api/two-factor/disable", JSON),
            new Sample("POST", "/api/two-factor/recovery-codes", JSON))),
        Map.entry("ban-appeal", List.of(new Sample("POST", "/api/auth/appeal", JSON))),
        Map.entry("data-export", List.of(new Sample("POST", "/api/users/me/export", JSON))),
        Map.entry("signup", List.of(new Sample("POST", "/api/users/signup", JSON))),
        Map.entry("check-user", List.of(new Sample("POST", "/api/users/check-user", JSON))),
        Map.entry("likes", List.of(new Sample("POST", "/api/likes/users/42/like", null))),
        Map.entry("matches", List.of(new Sample("POST", "/api/matches", null))),
        Map.entry("image-upload", List.of(new Sample("POST", "/api/users/me/images", MULTIPART))),
        Map.entry("send-verification", List.of(new Sample("POST", "/api/auth/send-verification", null))),
        Map.entry("forgot-password", List.of(new Sample("POST", "/api/auth/forgot-password", JSON))),
        Map.entry("verify", List.of(new Sample("POST", "/api/auth/verify", null))),
        Map.entry("reset-password", List.of(new Sample("POST", "/api/auth/reset-password", JSON))),
        Map.entry("complaint", List.of(new Sample("POST", "/api/complaints", MULTIPART))),
        Map.entry("chat-photo-report", List.of(new Sample("POST", "/api/complaints/chat-photo", JSON))),
        Map.entry("profile-lookup", List.of(new Sample("GET", "/api/users/42", null))),
        Map.entry("discover", List.of(new Sample("GET", "/api/discover", null))),
        Map.entry("verification", List.of(
            new Sample("POST", "/api/users/me/verification", null),
            new Sample("POST", "/api/users/me/verification/selfie", MULTIPART))),
        Map.entry("pass", List.of(new Sample("POST", "/api/discover/42/pass", null), new Sample("DELETE", "/api/discover/42/pass", null))),
        Map.entry("password-change", List.of(
            new Sample("PUT", "/api/users/me/password", JSON),
            new Sample("PUT", "/api/admin/me/password", JSON))),
        Map.entry("location-update", List.of(new Sample("PUT", "/api/users/me/location", JSON))),
        Map.entry("account-delete", List.of(new Sample("DELETE", "/api/users/42", JSON))),
        Map.entry("push-challenge", List.of(new Sample("POST", "/api/notifications/fcm-token/challenge", JSON))),
        Map.entry("chat-photo", List.of(new Sample("POST", "/api/conversations/42/images", MULTIPART))),
        Map.entry("message-change", List.of(new Sample("PUT", "/api/messages/42", JSON), new Sample("DELETE", "/api/messages/42", null)))
    );

    @Autowired
    private List<RateLimitRule> rules;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void everyRuleHasASample(){
        assertThat(SAMPLES.keySet())
            .as("add a sample for each new rule")
            .containsExactlyInAnyOrderElementsOf(rules.stream().map(RateLimitRule::name).collect(Collectors.toSet()));
    }

    @Test
    void everyRuleFiresOnARequestThatAControllerServes() throws Exception {
        for(RateLimitRule rule : rules){
            for(Sample sample : SAMPLES.getOrDefault(rule.name(), List.of())){
                MockHttpServletRequest request = request(sample);

                assertThat(rule.matcher().test(request)).as("rule %s matches %s %s", rule.name(), sample.method(), sample.path()).isTrue();
                assertThat(servedByAController(request)).as("%s %s is a real endpoint", sample.method(), sample.path()).isTrue();
            }
        }
    }

    @Test
    void theOldLikesPathIsNotAnEndpoint() throws Exception {
        assertThat(servedByAController(request(new Sample("POST", "/api/likes", null)))).isFalse();
    }

    @Test
    void theLikesRuleIgnoresOtherLikeRequests(){
        RateLimitRule likes = rules.stream().filter(rule -> rule.name().equals("likes")).findFirst().orElseThrow();

        assertThat(likes.matcher().test(request(new Sample("GET", "/api/likes/mylikes", null)))).isFalse();
        assertThat(likes.matcher().test(request(new Sample("DELETE", "/api/likes/7", null)))).isFalse();
        assertThat(likes.matcher().test(request(new Sample("POST", "/api/likes/users/abc/like", null)))).isFalse();
    }

    private boolean servedByAController(MockHttpServletRequest request) throws Exception {
        try{
            HandlerExecutionChain chain = mappings.getHandler(request);
            return chain != null && chain.getHandler() instanceof HandlerMethod;
        } catch(Exception e){
            return false;
        }
    }

    private static MockHttpServletRequest request(Sample sample){
        MockHttpServletRequest request = new MockHttpServletRequest(sample.method(), sample.path());
        request.setServletPath(sample.path());
        if(sample.contentType() != null){
            request.setContentType(sample.contentType());
        }
        return request;
    }
}
