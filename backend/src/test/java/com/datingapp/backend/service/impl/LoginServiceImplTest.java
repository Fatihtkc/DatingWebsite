package com.datingapp.backend.service.impl;

import org.springframework.jdbc.core.JdbcTemplate;
import com.datingapp.backend.security.ratelimit.RateLimitStore;
import com.datingapp.backend.service.EmailService;
import com.datingapp.backend.service.OtpHashService;
import com.datingapp.backend.service.OtpService;
import com.datingapp.backend.service.KnownDeviceService;
import com.datingapp.backend.service.TwoFactorService;
import com.datingapp.backend.records.LoginResult;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.enums.LoginStep;
import com.datingapp.backend.dto.LoginRequestDTO;
import com.datingapp.backend.exception.AccountBannedException;
import com.datingapp.backend.exception.InvalidCredentialsException;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.PasswordUtil;
import com.datingapp.backend.service.LoginAttemptService;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Phase 4: login failures map to INVALID_CREDENTIALS (one message for both causes) and ACCOUNT_BANNED. */
@ExtendWith(MockitoExtension.class)
class LoginServiceImplTest {

    private static final String EMAIL = "member@example.test";
    private static final String IP = "203.0.113.7";

    @Mock private UserRepository userRepository;
    @Mock private ModeratorRepository moderatorRepository;
    @Mock private ManagerRepository managerRepository;
    @Mock private PasswordUtil passwordUtil;
    @Mock private LoginAttemptService loginAttemptService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private JwtUtil jwtUtil;
    @Mock private TwoFactorService twoFactor;
    @Mock private KnownDeviceService knownDevices;
    @Mock private OtpService otpService;
    @Mock private OtpHashService otpHashService;
    @Mock private EmailService emailService;
    @Mock private RateLimitStore rateLimits;
    @Mock private JdbcTemplate jdbc;
    @Mock private com.datingapp.backend.service.BanAppealService appeals;

    @Test
    void tokensCarryTheStoredEmailTheAccountTableAndItsVersion(){
        // MySQL compares e-mails case-insensitively, so a differently typed address still finds the row; the
        // tokens must carry the stored value, which is what every token check compares against.
        User stored = user(false);
        stored.setTokenVersion(4);
        // Phase 6b: the typed address is normalised before the lookup.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(stored));
        when(passwordUtil.checkPassword("Password12345", "stored-hash")).thenReturn(true);
        when(jwtUtil.generateJwtToken(org.mockito.ArgumentMatchers.any())).thenReturn("access");
        when(refreshTokenService.create(org.mockito.ArgumentMatchers.any())).thenReturn("refresh");

        LoginRequestDTO dto = new LoginRequestDTO();
        dto.setEmail("  MEMBER@Example.test ");
        dto.setPassword("Password12345");
        loginService.login(dto, IP, null);

        org.mockito.ArgumentCaptor<CustomUserDetails> issued = org.mockito.ArgumentCaptor.forClass(CustomUserDetails.class);
        verify(refreshTokenService).create(issued.capture());
        org.assertj.core.api.Assertions.assertThat(issued.getValue().getEmail()).isEqualTo(EMAIL);
        org.assertj.core.api.Assertions.assertThat(issued.getValue().getRole()).isEqualTo(Role.USER);
        org.assertj.core.api.Assertions.assertThat(issued.getValue().getTokenVersion()).isEqualTo(4);
    }

    @InjectMocks
    private LoginServiceImpl loginService;

    @Test
    void unknownEmailIsInvalidCredentials(){
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(moderatorRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(managerRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> loginService.login(request("Password12345"), IP, null))
            .isInstanceOf(InvalidCredentialsException.class)
            .hasMessage(InvalidCredentialsException.MESSAGE);
    }

    @Test
    void anUnknownEmailCostsOneBcryptCheckAndIsRecordedLikeAWrongPassword(){
        // S9: same work and same lockout bookkeeping as for an existing account.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(moderatorRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(managerRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordUtil.encodePassword(org.mockito.ArgumentMatchers.anyString())).thenReturn("$2a$10$dummy");

        LoginRequestDTO dto = request("Password12345");
        dto.setEmail(" Member@EXAMPLE.test ");

        assertThatThrownBy(() -> loginService.login(dto, IP, null)).isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> loginService.login(dto, IP, null)).isInstanceOf(InvalidCredentialsException.class);

        verify(passwordUtil, org.mockito.Mockito.times(2)).checkPassword("Password12345", "$2a$10$dummy");
        verify(passwordUtil, org.mockito.Mockito.times(1)).encodePassword(org.mockito.ArgumentMatchers.anyString());
        verify(loginAttemptService, org.mockito.Mockito.times(2)).recordAttempt(EMAIL, IP, IP, false);
        verify(loginAttemptService, org.mockito.Mockito.times(2)).isLocked(EMAIL, IP, IP);
    }

    @Test
    void wrongPasswordIsTheSameInvalidCredentialsAndIsRecorded(){
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(false)));
        when(passwordUtil.checkPassword("wrong", "stored-hash")).thenReturn(false);

        assertThatThrownBy(() -> loginService.login(request("wrong"), IP, null))
            .isInstanceOf(InvalidCredentialsException.class)
            .hasMessage(InvalidCredentialsException.MESSAGE);

        verify(loginAttemptService).recordAttempt(EMAIL, IP, IP, false);
    }

    @Test
    void bannedAccountWithTheRightPasswordIsAccountBannedAndGetsNoTokens(){
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(true)));
        when(passwordUtil.checkPassword("Password12345", "stored-hash")).thenReturn(true);

        assertThatThrownBy(() -> loginService.login(request("Password12345"), IP, null))
            .isInstanceOf(AccountBannedException.class);

        verify(refreshTokenService, never()).create(any());
    }

    @Test
    void bannedAccountWithAWrongPasswordLooksLikeAnyWrongPassword(){
        // The ban is only revealed to someone who knows the password.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(true)));
        when(passwordUtil.checkPassword("wrong", "stored-hash")).thenReturn(false);

        assertThatThrownBy(() -> loginService.login(request("wrong"), IP, null))
            .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void guessesElsewhereNeverStopAKnownBrowser(){
        // S11: the browser is counted on its own and needs no e-mailed code, however many failures the e-mail has.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(false)));
        when(knownDevices.isKnown("browser", Role.USER, 5L)).thenReturn(true);
        when(passwordUtil.checkPassword("Password12345", "stored-hash")).thenReturn(true);

        LoginResult result = loginService.login(request("Password12345"), IP, "browser");

        assertThat(result.session()).isNotNull();
        verify(loginAttemptService).isLocked(EMAIL, "device:browser", IP);
        verify(loginAttemptService, never()).isUnderAttack(any());
    }

    @Test
    void anUnknownBrowserNeedsAnEmailedCodeWhileSomebodyIsGuessing(){
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(false)));
        when(passwordUtil.checkPassword("Password12345", "stored-hash")).thenReturn(true);
        when(loginAttemptService.isUnderAttack(EMAIL)).thenReturn(true);
        when(rateLimits.tryConsume(any(), any())).thenReturn(true);
        when(otpService.generateOtp()).thenReturn("123456");

        LoginResult result = loginService.login(request("Password12345"), IP, null);

        assertThat(result.session()).isNull();
        assertThat(result.challenge().step()).isEqualTo(LoginStep.EMAIL_CODE);
        verify(emailService).sendLoginCodeEmail(eq(EMAIL), eq("123456"), anyString());
        verify(refreshTokenService, never()).create(any());
    }

    @Test
    void staffWithoutTwoStepVerificationMustSetItUpFirst(){
        Moderator moderator = new Moderator();
        moderator.setId(3L);
        moderator.setEmail(EMAIL);
        moderator.setPassword("stored-hash");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(moderatorRepository.findByEmail(EMAIL)).thenReturn(Optional.of(moderator));
        when(passwordUtil.checkPassword("Password12345", "stored-hash")).thenReturn(true);

        LoginResult result = loginService.login(request("Password12345"), IP, null);

        assertThat(result.challenge().step()).isEqualTo(LoginStep.TOTP_SETUP);
        verify(refreshTokenService, never()).create(any());
    }

    private static LoginRequestDTO request(String password){
        LoginRequestDTO dto = new LoginRequestDTO();
        dto.setEmail(EMAIL);
        dto.setPassword(password);
        return dto;
    }

    private static User user(boolean banned){
        User user = new User();
        user.setId(5L);
        user.setUsername("member");
        user.setEmail(EMAIL);
        user.setPassword("stored-hash");
        user.setBanned(banned);
        return user;
    }
}
