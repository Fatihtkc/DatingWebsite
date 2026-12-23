package com.datingapp.backend.config;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the security overrides in pom.xml (2026-12-24): Spring Boot 3.5.16 manages older versions, so a dependency
 * update that drops an override would silently bring a known problem back.
 * <ul>
 *   <li>httpclient5 5.6.4+: Firebase sends FCM through its async client (ApacheHttp2Transport). With Boot's 5.5.2 that
 *       client accepted a certificate issued for another host (measured against wrong.host.badssl.com: HTTP 200;
 *       5.6.6 refuses it), GHSA-72q8-9rgw-5g6j.</li>
 *   <li>tomcat 10.1.63, netty 4.1.142: patch releases of the lines Boot uses.</li>
 * </ul>
 * Jackson is pinned by JacksonNumberParsingTest.
 */
class SecurityPatchedDependenciesTest {

    @Test
    void firebasesAsyncHttpClientVerifiesHostNames() {
        String version = org.apache.hc.client5.http.impl.async.HttpAsyncClients.class.getPackage().getImplementationVersion();
        assertThat(atLeast(version, 5, 6, 4)).as("httpclient5 %s", version).isTrue();
    }

    @Test
    void tomcatAndNettyCarryTheirPatches() {
        String tomcat = org.apache.catalina.util.ServerInfo.getServerNumber();
        assertThat(atLeast(tomcat, 10, 1, 63)).as("tomcat %s", tomcat).isTrue();
        String netty = io.netty.util.Version.identify().get("netty-handler").artifactVersion();
        assertThat(atLeast(netty, 4, 1, 142)).as("netty %s", netty).isTrue();
    }

    private static boolean atLeast(String version, int... minimum) {
        if (version == null) {
            return false;
        }
        int[] parts = Arrays.stream(version.split("[.-]")).limit(minimum.length).mapToInt(p -> p.matches("\\d+") ? Integer.parseInt(p) : 0).toArray();
        for (int i = 0; i < minimum.length; i++) {
            int part = i < parts.length ? parts[i] : 0;
            if (part != minimum[i]) {
                return part > minimum[i];
            }
        }
        return true;
    }
}
