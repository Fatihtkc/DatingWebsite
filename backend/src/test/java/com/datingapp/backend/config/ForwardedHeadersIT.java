package com.datingapp.backend.config;

import com.datingapp.backend.support.MySqlTestcontainersConfig;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 10 (root S7): behind a reverse proxy, Tomcat takes the client address and scheme from X-Forwarded-For /
 * X-Forwarded-Proto only when the direct peer is a trusted proxy (server.tomcat.remoteip.internal-proxies, set
 * from TRUSTED_PROXIES in prod). Checked on a real server through the IP-keyed check-user rate limit (20 per
 * minute) and the HSTS header, which is only sent on HTTPS requests. The test client always connects from
 * 127.0.0.1, so the two nested contexts trust it or not.
 */
class ForwardedHeadersIT {

    private static final String SETTINGS = "server.request.header.forwarded.strategy=web-server";

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {SETTINGS, "server.tomcat.remoteip.internal-proxies=127\\.0\\.0\\.1"})
    @ActiveProfiles("test")
    @Import(MySqlTestcontainersConfig.class)
    class FromATrustedProxy {

        @LocalServerPort int port;

        @Test
        void eachForwardedClientHasItsOwnRateLimit() throws Exception {
            List<Integer> statuses = new ArrayList<>();
            for(int i = 0; i < 25; i++){
                statuses.add(checkUser(port, randomClient(), null).statusCode());
            }
            assertThat(statuses).as("25 different clients, 20 allowed each").doesNotContain(429);
        }

        @Test
        void oneForwardedClientIsStillLimited() throws Exception {
            String client = randomClient();
            List<Integer> statuses = new ArrayList<>();
            for(int i = 0; i < 21; i++){
                statuses.add(checkUser(port, client, null).statusCode());
            }
            assertThat(statuses.subList(0, 20)).doesNotContain(429);
            assertThat(statuses.get(20)).isEqualTo(429);
        }

        @Test
        void theForwardedSchemeMakesTheRequestSecure() throws Exception {
            HttpResponse<String> https = checkUser(port, randomClient(), "https");
            assertThat(https.headers().firstValue("Strict-Transport-Security")).hasValueSatisfying(value ->
                assertThat(value).contains("max-age=31536000").contains("includeSubDomains"));

            assertThat(checkUser(port, randomClient(), null).headers().firstValue("Strict-Transport-Security")).isEmpty();
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {SETTINGS, "server.tomcat.remoteip.internal-proxies=10\\.255\\.255\\.1"})
    @ActiveProfiles("test")
    @Import(MySqlTestcontainersConfig.class)
    class FromAnUntrustedPeer {

        @LocalServerPort int port;

        @Test
        void forgedForwardedAddressesAreIgnored() throws Exception {
            List<Integer> statuses = new ArrayList<>();
            for(int i = 0; i < 21; i++){
                statuses.add(checkUser(port, randomClient(), null).statusCode());
            }
            // Every request counts against the real peer, whatever address it claims.
            assertThat(statuses.subList(0, 20)).doesNotContain(429);
            assertThat(statuses.get(20)).isEqualTo(429);
        }

        @Test
        void aForgedSchemeIsIgnored() throws Exception {
            assertThat(checkUser(port, randomClient(), "https").headers().firstValue("Strict-Transport-Security")).isEmpty();
        }
    }

    /** As in prod (app.require-ssl=true): plain HTTP is redirected, HTTPS forwarded by the trusted proxy is served. */
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {SETTINGS, "server.tomcat.remoteip.internal-proxies=127\\.0\\.0\\.1", "app.require-ssl=true"})
    @ActiveProfiles("test")
    @Import(MySqlTestcontainersConfig.class)
    class WithHttpsRequired {

        @LocalServerPort int port;

        @Test
        void plainHttpIsRedirectedToHttps() throws Exception {
            // As the proxy forwards a plain-HTTP request: Tomcat then sees scheme http on port 80, which Spring maps to 443.
            // (Hit directly on a port without such a mapping, the redirect cannot be built; prod is only reached through the proxy.)
            HttpResponse<String> response = checkUser(port, randomClient(), "http");
            assertThat(response.statusCode()).isEqualTo(302);
            assertThat(response.headers().firstValue("Location")).hasValueSatisfying(location -> assertThat(location).startsWith("https://"));
        }

        @Test
        void httpsFromTheTrustedProxyIsServed() throws Exception {
            assertThat(checkUser(port, randomClient(), "https").statusCode()).as("served: a new address is free").isEqualTo(200);
        }
    }

    private static HttpResponse<String> checkUser(int port, String forwardedFor, String forwardedProto) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        // S9 (2026-12-22): the address travels in a JSON body, never in the URL.
        String body = "{\"email\":\"fwd-" + suffix + "@example.test\",\"username\":\"fwd_" + suffix + "\"}";
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/users/check-user"))
            .header("X-Forwarded-For", forwardedFor)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
        if(forwardedProto != null){
            request.header("X-Forwarded-Proto", forwardedProto);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static final java.util.concurrent.atomic.AtomicInteger NEXT_CLIENT = new java.util.concurrent.atomic.AtomicInteger(1);

    /** A documentation-range address (TEST-NET-2 / TEST-NET-3), different on every call. */
    private static String randomClient(){
        int n = NEXT_CLIENT.getAndIncrement();
        return (n < 255 ? "198.51.100." : "203.0.113.") + (n % 254 + 1);
    }
}
