package com.datingapp.backend.web;

import com.datingapp.backend.records.LoginResult;
import com.datingapp.backend.enums.LoginStep;
import com.datingapp.backend.dto.LoginChallengeDTO;
import jakarta.servlet.http.Cookie;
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
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
        when(loginService.login(any(LoginRequestDTO.class), anyString(), any()))
            .thenReturn(LoginResult.signedIn(new JwtResponseDTO(5L, "member", "access-token", "refresh-token", Role.USER), "device-token"));

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"member@example.test\",\"password\":\"Password12345\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(5))
            .andExpect(jsonPath("$.username").value("member"))
            .andExpect(jsonPath("$.token").value("access-token"))
            .andExpect(jsonPath("$.recoveryCodes").doesNotExist())
            .andExpect(cookie().value("soulm_device", "device-token"))
            .andExpect(cookie().httpOnly("soulm_device", true))
            .andExpect(jsonPath("$.refreshToken").doesNotExist())
            .andExpect(header().string("Set-Cookie", allOf(startsWith("soulm_refresh=refresh-token;"), containsString("Path=/api/auth"),
                containsString("Max-Age=2592000"), containsString("HttpOnly"), containsString("SameSite=Strict"), not(containsString("Secure")))))
            .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void aLoginWithAnotherStepAnswersWithTheChallengeAndNoCookie() throws Exception {
        when(loginService.login(any(LoginRequestDTO.class), anyString(), any()))
            .thenReturn(LoginResult.next(new LoginChallengeDTO("challenge-token", LoginStep.TOTP)));

        mockMvc.perform(post("/api/auth/login")
                .with(fromAddress("198.51.100.23"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"member@example.test\",\"password\":\"Password12345\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.challenge").value("challenge-token"))
            .andExpect(jsonPath("$.step").value("TOTP"))
            .andExpect(jsonPath("$.token").doesNotExist())
            .andExpect(header().doesNotExist("Set-Cookie"));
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
        when(loginService.login(any(LoginRequestDTO.class), anyString(), any())).thenThrow(new InvalidCredentialsException());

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
        when(loginService.login(any(LoginRequestDTO.class), anyString(), any())).thenThrow(new AccountBannedException(com.datingapp.backend.enums.BanReason.SCAM));

        mockMvc.perform(post("/api/auth/login")
                .with(fromAddress("198.51.100.22"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"member@example.test\",\"password\":\"Password12345\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_BANNED"))
            .andExpect(jsonPath("$.reason").value("SCAM"));
    }

    @Test
    void refusedRefreshIs401InvalidRefreshTokenWithOneMessage() throws Exception {
        // The frontend (sessionManager.renew) treats any 4xx except 429 as "session gone" and logs out.
        when(refreshTokenService.refresh("dead-token")).thenThrow(new InvalidRefreshTokenException());

        mockMvc.perform(post("/api/auth/refresh")
                .cookie(new Cookie("soulm_refresh", "dead-token")))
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
                .cookie(new Cookie("soulm_refresh", "some-refresh-token")))
            .andExpect(status().isNoContent())
            .andExpect(cookie().maxAge("soulm_refresh", 0))
            .andExpect(cookie().path("soulm_refresh", "/api/auth"));

        verify(refreshTokenService).revoke("some-refresh-token");
    }

    @Test
    void refreshRotatesTheCookieAndNeverShowsTheTokenToScripts() throws Exception {
        when(refreshTokenService.refresh("current")).thenReturn(new RefreshTokenService.AuthTokens(5L, "member", "new-access", "next", Role.USER));

        mockMvc.perform(post("/api/auth/refresh").cookie(new Cookie("soulm_refresh", "current")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").value("new-access"))
            .andExpect(jsonPath("$.refreshToken").doesNotExist())
            .andExpect(cookie().value("soulm_refresh", "next"))
            .andExpect(cookie().httpOnly("soulm_refresh", true));
    }

    @Test
    void withoutTheCookieARefreshIsRefusedAndATokenInTheBodyIsIgnored() throws Exception {
        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"current\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        mockMvc.perform(post("/api/auth/logout")).andExpect(status().isNoContent());

        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void anotherOriginCannotUseTheCookie() throws Exception {
        for (String path : new String[]{"/api/auth/refresh", "/api/auth/logout"}){
            mockMvc.perform(post(path).header("Origin", "https://evil.example.test").cookie(new Cookie("soulm_refresh", "current")))
                .andExpect(status().isForbidden());
        }
        verifyNoInteractions(refreshTokenService);
    }
}
