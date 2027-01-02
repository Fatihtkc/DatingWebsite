package com.datingapp.backend.controller;

import org.springframework.http.HttpStatus;
import com.datingapp.backend.dto.BanAppealRequestDTO;
import com.datingapp.backend.records.LoginResult;
import com.datingapp.backend.dto.TwoFactorSetupDTO;
import com.datingapp.backend.dto.LoginVerifyRequestDTO;
import com.datingapp.backend.dto.LoginSetupRequestDTO;
import org.springframework.http.HttpHeaders;
import com.datingapp.backend.security.SessionCookies;
import com.datingapp.backend.exception.InvalidRefreshTokenException;
import org.springframework.security.access.prepost.PreAuthorize;
import com.datingapp.backend.service.LoginService;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.LoginRequestDTO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthenticationController{

    private final LoginService loginService;
    private final RefreshTokenService refreshTokenService;
    private final SessionCookies sessionCookies;


    /** A session (JwtResponseDTO) or, when the login has another step, a LoginChallengeDTO. */
    @PostMapping("/login")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<?> authenticateUser(@Valid @RequestBody LoginRequestDTO loginRequest, HttpServletRequest request,
            @CookieValue(name = SessionCookies.DEVICE, required = false) String device){

        return answer(loginService.login(loginRequest, request.getRemoteAddr(), device));
    }

    /** One appeal per ban; the answer comes by e-mail. 401, 429 as for a login; 409 NOT_BANNED or ALREADY_APPEALED. */
    @PostMapping("/appeal")
    @PreAuthorize("permitAll()") // public: a banned member cannot sign in, so the request carries the password
    public ResponseEntity<Void> appealBan(@Valid @RequestBody BanAppealRequestDTO appeal, HttpServletRequest request,
            @CookieValue(name = SessionCookies.DEVICE, required = false) String device){

        loginService.appealBan(appeal, request.getRemoteAddr(), device);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/login/setup")
    @PreAuthorize("permitAll()") // public: the challenge proves the password
    public ResponseEntity<TwoFactorSetupDTO> beginSetup(@Valid @RequestBody LoginSetupRequestDTO request){
        return ResponseEntity.ok(loginService.beginSetup(request.challenge()));
    }

    /** Wrong code: 400 INVALID_CODE. Expired, used up (five codes) or unknown challenge: 401 LOGIN_EXPIRED. */
    @PostMapping("/login/verify")
    @PreAuthorize("permitAll()") // public: the challenge proves the password
    public ResponseEntity<?> verifyLogin(@Valid @RequestBody LoginVerifyRequestDTO request,
            @CookieValue(name = SessionCookies.DEVICE, required = false) String device){

        return answer(loginService.verify(request.challenge(), request.code(), device));
    }

    private ResponseEntity<?> answer(LoginResult result){
        return result.challenge() != null ? ResponseEntity.ok(result.challenge())
            : sessionCookies.signedIn(result.session(), result.deviceToken());
    }

     @PostMapping("/refresh")
     @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<JwtResponseDTO> refresh(@CookieValue(name = SessionCookies.REFRESH, required = false) String refreshToken){
        if(refreshToken == null || refreshToken.isBlank()){
            throw new InvalidRefreshTokenException();
        }
        var t = refreshTokenService.refresh(refreshToken);
        return sessionCookies.signedIn(new JwtResponseDTO(t.id(), t.username(), t.accessToken(), t.refreshToken(), t.role()));
    }

    @PostMapping("/logout")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<Void> logout(@CookieValue(name = SessionCookies.REFRESH, required = false) String refreshToken){
        if(refreshToken != null && !refreshToken.isBlank()){
            refreshTokenService.revoke(refreshToken);
        }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, sessionCookies.cleared()).build();
    }
}