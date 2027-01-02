package com.datingapp.backend.monitoring;

import com.datingapp.backend.support.MySqlTestcontainersConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** Health and metrics are on the management port only, without personal data, and nothing else is exposed there. */
// use-global-registry: the default of the application; Spring Boot turns it off in tests.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "management.metrics.use-global-registry=true")
@AutoConfigureMetrics
@ActiveProfiles("test")
@Import(MySqlTestcontainersConfig.class)
class MonitoringIT {

    @LocalServerPort int port;
    @LocalManagementPort int managementPort;
    @Autowired QueueGauges gauges;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void healthAndMetricsAreServedOnTheManagementPortOnly() throws Exception {
        assertThat(get(managementPort, "/actuator/health/readiness").body()).contains("\"UP\"").doesNotContain("MySQL");
        assertThat(get(managementPort, "/actuator/health/liveness").statusCode()).isEqualTo(200);
        assertThat(get(port, "/actuator/health").statusCode()).as("the public port asks for a login").isEqualTo(401);
        assertThat(get(port, "/actuator/prometheus").statusCode()).isEqualTo(401);
        for (String closed : new String[]{"env", "beans", "heapdump", "loggers", "configprops"}){
            assertThat(get(managementPort, "/actuator/" + closed).statusCode()).as(closed).isEqualTo(401);
        }
    }

    @Test
    void theMetricsHoldOurCountersAndNoPersonalData() throws Exception {
        HttpRequest login = HttpRequest.newBuilder(uri(port, "/api/auth/login")).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"metrics.probe@soulm.test\",\"password\":\"Wrong-Password1\"}")).build();
        HttpResponse<String> refused = http.send(login, HttpResponse.BodyHandlers.ofString());
        assertThat(refused.statusCode()).isEqualTo(401);
        assertThat(refused.headers().firstValue(RequestIdFilter.HEADER)).isPresent();
        gauges.refresh();

        String metrics = get(managementPort, "/actuator/prometheus").body();
        assertThat(metrics)
            .contains("soulm_logins_total{result=\"bad_credentials\"}")
            .contains("soulm_queue_size{queue=\"photos\"}")
            .contains("soulm_chat_sessions").contains("http_server_requests_seconds_bucket").contains("hikaricp_connections_pending")
            .contains("disk_free_bytes")
            .doesNotContain("metrics.probe");
    }

    private HttpResponse<String> get(int onPort, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(onPort, path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static URI uri(int port, String path){
        return URI.create("http://localhost:" + port + path);
    }
}
