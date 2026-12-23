package com.datingapp.backend.web;

import com.datingapp.backend.controller.AuthenticationController;
import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.LoginRequestDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.AccountBannedException;
import com.datingapp.backend.exception.InvalidCredentialsException;
import com.datingapp.backend.exception.InvalidRefreshTokenException;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import com.datingapp.backend.service.LoginService;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pins the public auth contract the frontend relies on (frontend/src/features/auth/authApi.ts):
 * login is anonymous, answers JwtResponseDTO with the access token named `token`, and reports
 * validation errors as 400 VALIDATION_FAILED with per-field messages.
 */
@WebMvcTest(AuthenticationController.class)
@SecuredWebMvcTest
class AuthenticationControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LoginService loginService;

    @MockitoBean
    private RefreshTokenService refreshTokenService;

    @Test
    void loginIsPublicAndReturnsTheTokenContract() throws Exception {
        when(loginService.login(any(LoginRequestDTO.class), anyString()))
            .thenReturn(new JwtResponseDTO(5L, "member", "access-token", "refresh-token", Role.USER));

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"member@example.test\",\"password\":\"Password12345\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(5))
            .andExpect(jsonPath("$.username").value("member"))
            .andExpect(jsonPath("$.token").value("access-token"))
            .andExpect(jsonPath("$.refreshToken").value("refresh-token"))
            .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void loginValidationErrorsAreReportedPerField() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"not-an-email\",\"password\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.email").exists())
            .andExpect(jsonPath("$.fieldErrors.password").exists());

        verifyNoInteractions(loginService);
    }

    @Test
    void wrongCredentialsAre401InvalidCredentials() throws Exception {
        when(loginService.login(any(LoginRequestDTO.class), anyString())).thenThrow(new InvalidCredentialsException());

        mockMvc.perform(post("/api/auth/login")
                .with(fromAddress("198.51.100.21"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"member@example.test\",\"password\":\"wrong-password\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
            .andExpect(jsonPath("$.message").value(InvalidCredentialsException.MESSAGE));
    }

    @Test
    void bannedAccountIs403AccountBanned() throws Exception {
        when(loginService.login(any(LoginRequestDTO.class), anyString())).thenThrow(new AccountBannedException());

        mockMvc.perform(post("/api/auth/login")
                .with(fromAddress("198.51.100.22"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"member@example.test\",\"password\":\"Password12345\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_BANNED"));
    }

    @Test
    void refusedRefreshIs401InvalidRefreshTokenWithOneMessage() throws Exception {
        // The frontend (sessionManager.renew) treats any 4xx except 429 as "session gone" and logs out.
        when(refreshTokenService.refresh("dead-token")).thenThrow(new InvalidRefreshTokenException());

        mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"dead-token\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
            .andExpect(jsonPath("$.message").value(InvalidRefreshTokenException.MESSAGE));
    }

    /** Each login test uses its own address so the login rate limit (5 per minute per IP) never interferes. */
    private static RequestPostProcessor fromAddress(String ip){
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    @Test
    void logoutIsPublicAndRevokesTheTokenFamily() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"some-refresh-token\"}"))
            .andExpect(status().isNoContent());

        verify(refreshTokenService).revoke("some-refresh-token");
    }
}
