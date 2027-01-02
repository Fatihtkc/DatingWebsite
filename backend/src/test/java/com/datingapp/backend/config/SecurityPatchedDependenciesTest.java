package com.datingapp.backend.config;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Versions that carry known security fixes. Spring Boot 4 manages them (the Boot 3 overrides are gone); this fails if
 * a later change brings an older one back.
 * <ul>
 *   <li>httpclient5 5.6.4+: Firebase sends FCM through its async client (ApacheHttp2Transport). With Boot's 5.5.2 that
 *       client accepted a certificate issued for another host (measured against wrong.host.badssl.com: HTTP 200;
 *       5.6.6 refuses it), GHSA-72q8-9rgw-5g6j.</li>
 *   <li>tomcat 11.0.30, netty 4.2.22: the patch releases Boot 4.2.1 brought.</li>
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
        assertThat(atLeast(tomcat, 11, 0, 30)).as("tomcat %s", tomcat).isTrue();
        String netty = io.netty.util.Version.identify().get("netty-handler").artifactVersion();
        assertThat(atLeast(netty, 4, 2, 22)).as("netty %s", netty).isTrue();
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
