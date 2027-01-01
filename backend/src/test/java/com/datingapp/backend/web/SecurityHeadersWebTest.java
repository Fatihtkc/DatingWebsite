package com.datingapp.backend.web;

import com.datingapp.backend.controller.NotificationController;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.NotificationService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

/**
 * Phase 10: response headers and CORS. API answers are never cached, sniffed or framed and send no referrer;
 * HSTS goes out on HTTPS. Only the configured origin, the listed methods (no PATCH) and the two listed request
 * headers pass a CORS preflight. The test profile's origin is http://localhost:3000.
 */
@WebMvcTest(NotificationController.class)
@SecuredWebMvcTest
class SecurityHeadersWebTest {

    private static final String ORIGIN = "http://localhost:3000";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NotificationService notificationService;

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void apiResponsesCarryTheSecurityHeaders() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("X-Frame-Options", "DENY"))
            .andExpect(header().string("Referrer-Policy", "no-referrer"))
            .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
            .andExpect(header().doesNotExist("Strict-Transport-Security"));
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void hstsIsSentOnHttps() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count").secure(true))
            .andExpect(header().string("Strict-Transport-Security", "max-age=31536000 ; includeSubDomains"));
    }

    @Test
    void theConfiguredOriginPassesAPreflight() throws Exception {
        mockMvc.perform(preflight(ORIGIN, "PUT", "Authorization, Content-Type"))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ORIGIN))
            .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void anotherOriginIsRefused() throws Exception {
        mockMvc.perform(preflight("https://evil.example.test", "GET", "Authorization"))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mockMvc.perform(preflight("http://127.0.0.1:3000", "GET", "Authorization"))
            .andExpect(status().isForbidden());
    }

    @Test
    void patchAndUnlistedHeadersAreRefused() throws Exception {
        mockMvc.perform(preflight(ORIGIN, "PATCH", "Content-Type")).andExpect(status().isForbidden());
        mockMvc.perform(preflight(ORIGIN, "GET", "X-Custom-Header")).andExpect(status().isForbidden());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder preflight(String origin, String method, String headers){
        return options("/api/notifications/unread-count")
            .header(HttpHeaders.ORIGIN, origin)
            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, headers);
    }
}
