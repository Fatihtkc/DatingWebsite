package com.datingapp.backend.service.impl;

import com.datingapp.backend.service.Translations;
import com.datingapp.backend.service.BanAppealService;
import com.datingapp.backend.dto.BanAppealRequestDTO;
import com.datingapp.backend.enums.BanReason;
import java.util.List;
import java.time.LocalDateTime;
import java.time.Duration;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.Bandwidth;
import com.datingapp.backend.service.TwoFactorService;
import com.datingapp.backend.service.OtpService;
import com.datingapp.backend.service.OtpHashService;
import com.datingapp.backend.service.KnownDeviceService;
import com.datingapp.backend.service.EmailService;
import com.datingapp.backend.service.CustomUserDetailsService;
import com.datingapp.backend.security.ratelimit.RateLimitStore;
import com.datingapp.backend.security.Tokens;
import com.datingapp.backend.security.ClientAddress;
import com.datingapp.backend.records.LoginResult;
import com.datingapp.backend.exception.CodedException;
import com.datingapp.backend.enums.LoginStep;
import com.datingapp.backend.dto.TwoFactorSetupDTO;
import com.datingapp.backend.dto.LoginChallengeDTO;
import com.datingapp.backend.monitoring.AppMetrics;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.LoginRequestDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.TooManyLoginAttemptsException;
import com.datingapp.backend.model.Manager;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.security.PasswordUtil;
import com.datingapp.backend.service.LoginAttemptService;
import com.datingapp.backend.service.LoginService;
import com.datingapp.backend.service.RefreshTokenService;

import lombok.RequiredArgsConstructor;

import java.util.Optional;

import com.datingapp.backend.exception.AccountBannedException;
import com.datingapp.backend.security.EmailNormalizer;
import java.util.UUID;
import com.datingapp.backend.exception.InvalidCredentialsException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LoginServiceImpl implements LoginService {

    private final UserRepository userRepository;
    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;
    private final PasswordUtil passwordUtil;
    private final LoginAttemptService loginAttemptService;
    private final RefreshTokenService refreshTokenService;
    private final JwtUtil jwtUtil;
    private final TwoFactorService twoFactor;
    private final KnownDeviceService knownDevices;
    private final CustomUserDetailsService accounts;
    private final OtpService otpService;
    private final OtpHashService otpHashService;
    private final EmailService emailService;
    private final RateLimitStore rateLimits;
    private final JdbcTemplate jdbc;
    private final BanAppealService appeals;

    private record LoginUser(Long id, String username, String email, String password, Role role, boolean banned, BanReason banReason, int tokenVersion){}

    /** Somebody who gave the right password; {@code source} is what their failures are counted against. */
    private record Checked(LoginUser user, String source, boolean known){}

    private record Pending(String hash, CustomUserDetails account, LoginStep step, String codeHash){}

    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(10);
    private static final int MAX_CODE_ATTEMPTS = 5;
    private static final BucketConfiguration LOGIN_CODES = BucketConfiguration.builder()
        .addLimit(Bandwidth.builder().capacity(5).refillGreedy(5, Duration.ofHours(1)).build()).build();

    private volatile String dummyHash;

    @Override
    public void appealBan(BanAppealRequestDTO request, String remoteAddress, String deviceToken){
        LoginUser person = checkPassword(EmailNormalizer.normalize(request.email()), request.password(), ClientAddress.key(remoteAddress), deviceToken).user();
        if(!person.banned()){ // staff, too: they have no bans
            throw new CodedException(HttpStatus.CONFLICT, "NOT_BANNED", "This account isn't suspended. You can log in.");
        }
        appeals.submit(person.id(), request.message());
    }

    /** The lockout and the password check, the same for a login and a ban appeal, so neither is a way around the other. */
    private Checked checkPassword(String email, String password, String ip, String deviceToken){

        Optional<LoginUser> found = findLoginUser(email);

        // S11: a lockout belongs to where the guesses come from, so nobody can lock somebody else's account. A browser
        // that logged in before is counted on its own, even behind the same address as whoever is guessing.
        boolean known = found.isPresent() && knownDevices.isKnown(deviceToken, found.get().role(), found.get().id());
        String source = known ? "device:" + deviceToken : ip;

        if(loginAttemptService.isLocked(email, source, ip)){
            AppMetrics.login("locked");
            throw new TooManyLoginAttemptsException("Too many failed attempts. Please try again later.");
        }

        // S9: the same work and the same bookkeeping whether or not the account exists. An unknown e-mail is
        // checked against a dummy BCrypt hash of the same cost, and its failure is recorded, so neither the
        // response time nor the lockout (429 after 5 failures) tells whether the address has an account.
        String hash = found.map(LoginUser::password).orElseGet(this::dummyHash);
        boolean passwordMatches = passwordUtil.checkPassword(password, hash);

        if(found.isEmpty() || !passwordMatches){

            loginAttemptService.recordAttempt(email, source, ip, false);

            AppMetrics.login("bad_credentials");
            throw new InvalidCredentialsException();
        }

        return new Checked(found.get(), source, known);
    }

    @Override
    public LoginResult login(LoginRequestDTO loginRequest, String remoteAddress, String deviceToken){

        // Normalised once: the lookup, the lockout key and the tokens all use the same form (Phase 6b).
        String email = EmailNormalizer.normalize(loginRequest.getEmail());
        String ip = ClientAddress.key(remoteAddress);
        Checked checked = checkPassword(email, loginRequest.getPassword(), ip, deviceToken);
        LoginUser loginUser = checked.user();

        if(loginUser.banned()){
            AppMetrics.login("banned");
            throw new AccountBannedException(loginUser.banReason());
        }

        loginAttemptService.recordAttempt(email, checked.source(), ip, true);

        CustomUserDetails account = new CustomUserDetails(loginUser.id(), loginUser.email(), loginUser.password(), loginUser.role(), false, loginUser.tokenVersion());

        if(twoFactor.isEnabled(account.getRole(), account.getId())){
            return LoginResult.next(challenge(account, LoginStep.TOTP, null));
        }
        if(!checked.known() && loginAttemptService.isUnderAttack(email)){
            return LoginResult.next(emailCode(account));
        }
        return setUpOrSignIn(account, loginUser.username(), deviceToken);
    }

    @Override
    @Transactional(noRollbackFor = CodedException.class)
    public TwoFactorSetupDTO beginSetup(String challenge){
        Pending pending = pending(challenge, LoginStep.TOTP_SETUP);
        return twoFactor.begin(pending.account());
    }

    @Override
    @Transactional(noRollbackFor = CodedException.class) // a wrong code is counted although the call fails
    public LoginResult verify(String challenge, String code, String deviceToken){

        Pending pending = pending(challenge, null);
        CustomUserDetails account = pending.account();
        List<String> recoveryCodes = null;

        jdbc.update("UPDATE login_challenges SET attempts = attempts + 1 WHERE token_hash = ?", pending.hash());
        try {
            switch(pending.step()){
                case TOTP -> twoFactor.check(account, code);
                case TOTP_SETUP -> recoveryCodes = twoFactor.enable(account, code);
                case EMAIL_CODE -> {
                    if(!hashOf(pending.hash(), code.trim()).equals(pending.codeHash())){
                        throw TwoFactorServiceImpl.invalidCode();
                    }
                }
            }
        } catch (CodedException e){
            AppMetrics.login("bad_code");
            throw e;
        }

        jdbc.update("DELETE FROM login_challenges WHERE token_hash = ?", pending.hash());

        if(pending.step() == LoginStep.EMAIL_CODE){
            return setUpOrSignIn(account, account.getUsername(), deviceToken);
        }
        return signIn(account, account.getUsername(), deviceToken, recoveryCodes);
    }

    private LoginResult setUpOrSignIn(CustomUserDetails account, String username, String deviceToken){
        if(account.getRole() != Role.USER){
            return LoginResult.next(challenge(account, LoginStep.TOTP_SETUP, null));
        }
        return signIn(account, username, deviceToken, null);
    }

    private LoginResult signIn(CustomUserDetails account, String username, String deviceToken, List<String> recoveryCodes){
        String access = jwtUtil.generateJwtToken(account);
        String refresh = refreshTokenService.create(account);
        AppMetrics.login("success");
        return LoginResult.signedIn(new JwtResponseDTO(account.getId(), username, access, refresh, account.getRole(), recoveryCodes),
            knownDevices.remember(deviceToken, account.getRole(), account.getId()));
    }

    private LoginChallengeDTO emailCode(CustomUserDetails account){
        // Its own limit: the address-wide one of sign-up codes can be used up by anybody, this one only with the password.
        if(!rateLimits.tryConsume("login-code:" + account.getRole() + ":" + account.getId(), LOGIN_CODES)){
            throw new TooManyLoginAttemptsException("Too many login codes were sent. Please try again later.");
        }
        String code = otpService.generateOtp();
        LoginChallengeDTO challenge = challenge(account, LoginStep.EMAIL_CODE, code);
        emailService.sendLoginCodeEmail(account.getEmail(), code, Translations.requested());
        return challenge;
    }

    private LoginChallengeDTO challenge(CustomUserDetails account, LoginStep step, String code){
        String token = Tokens.random();
        String hash = Tokens.sha256(token);
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("DELETE FROM login_challenges WHERE expires_at < ?", now);
        jdbc.update("""
            INSERT INTO login_challenges (token_hash, account_type, account_id, token_version, step, code_hash, expires_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """, hash, account.getRole().name(), account.getId(), account.getTokenVersion(), step.name(),
            code == null ? null : hashOf(hash, code), now.plus(CHALLENGE_TTL));
        return new LoginChallengeDTO(token, step);
    }

    /** The open login behind this challenge, locked until the transaction ends. Everything that closed it gives one answer. */
    private Pending pending(String token, LoginStep required){
        String hash = Tokens.sha256(token);
        return jdbc.query("SELECT * FROM login_challenges WHERE token_hash = ? AND expires_at > ? AND attempts < ? FOR UPDATE",
                (row, n) -> {
                    int version = row.getInt("token_version");
                    LoginStep step = LoginStep.valueOf(row.getString("step"));
                    String codeHash = row.getString("code_hash");
                    return accounts.loadAccount(Role.valueOf(row.getString("account_type")), row.getLong("account_id"))
                        .filter(account -> !account.isBanned() && account.getTokenVersion() == version) // banned or reset meanwhile
                        .map(account -> new Pending(hash, account, step, codeHash));
                }, hash, LocalDateTime.now(), MAX_CODE_ATTEMPTS).stream().flatMap(Optional::stream)
            .filter(pending -> required == null || pending.step() == required).findFirst()
            .orElseThrow(() -> new CodedException(HttpStatus.UNAUTHORIZED, "LOGIN_EXPIRED", "This login has expired. Please start again."));
    }

    private String hashOf(String challengeHash, String code){
        return otpHashService.hash(challengeHash, code, LoginStep.EMAIL_CODE.name());
    }

    /**
     * A BCrypt hash of a random secret, made once with the same encoder (and cost) as real passwords. Nothing can
     * match it; checking against it only costs the same time as checking a real password.
     */
    private String dummyHash(){
        String hash = dummyHash;
        if(hash == null){
            hash = passwordUtil.encodePassword(UUID.randomUUID().toString());
            dummyHash = hash;
        }
        return hash;
    }

    private Optional<LoginUser> findLoginUser(String email){

        // The stored e-mail (not the typed one) goes into the tokens: token checks compare it exactly.
        return userRepository.findByEmail(email)
                .map(user -> new LoginUser(user.getId(), user.getUsername(), user.getEmail(), user.getPassword(), Role.USER, user.isBanned(), user.getBanReason(), user.getTokenVersion()))
                .or(() -> moderatorRepository.findByEmail(email)
                        .map(m -> new LoginUser(m.getId(), m.getEmail(), m.getEmail(), m.getPassword(), Role.MODERATOR, false, null, m.getTokenVersion())))
                .or(() -> managerRepository.findByEmail(email)
                        .map(m -> new LoginUser(m.getId(), m.getEmail(), m.getEmail(), m.getPassword(), Role.MANAGER, false, null, m.getTokenVersion())));
    }

    @Override
    public Optional<User> findUserByEmail(String email){
        return userRepository.findByEmail(email);
    }
    
    @Override
    public Optional<Moderator> findModeratorByEmail(String email){
        return moderatorRepository.findByEmail(email);
    }
    
    @Override
    public Optional<Manager> findManagerByEmail(String email){
        return managerRepository.findByEmail(email);
    }

    @Override
    public boolean validatePassword(String rawPassword, String storedPassword){
        return passwordUtil.checkPassword(rawPassword, storedPassword);
    }

}
