package com.datingapp.backend.web;

import com.datingapp.backend.controller.UserController;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 3 (location privacy) contract of UserController: the location changes only through
 * PUT /api/users/me/location (USER only, validated, 10 per hour per user).
 */
@WebMvcTest(UserController.class)
@SecuredWebMvcTest
class UserLocationWebTest {

    private static final String ISTANBUL = """
        {"latitude":41.0082,"longitude":28.9784}
        """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    // ------------------------------------------------------------------ PUT /api/users/me/location

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void userCanUpdateTheirOwnLocation() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isNoContent());

        verify(userService).updateLocation(3L, 41.0082, 28.9784);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR)
    void staffWithTheSameNumericIdCannotMoveAMember() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        verifyNoInteractions(userService);
    }

    @Test
    void anonymousCannotUpdateALocation() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isUnauthorized());

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void locationOutOfRangeOrMissingIsAValidationError() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":91,\"longitude\":29}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.latitude").exists());

        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":41}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.longitude").exists());

        verify(userService, never()).updateLocation(anyLong(), anyDouble(), anyDouble());
    }

    @Test
    @WithMockAccount(id = 77, role = Role.USER, email = "rate-limited@example.test")
    void locationUpdatesAreLimitedTo10PerHourPerUser() throws Exception {
        // USER buckets are keyed by the account e-mail (RateLimitFilter uses auth.getName()), so this test
        // has its own e-mail and no other test in this cached context shares the bucket.
        for(int i = 0; i < 10; i++){
            mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
                .andExpect(status().isNoContent());
        }

        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isTooManyRequests());

        verify(userService, times(10)).updateLocation(77L, 41.0082, 28.9784);
    }
}
