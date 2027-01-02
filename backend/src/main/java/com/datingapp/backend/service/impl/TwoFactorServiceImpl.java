package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.StaffActionType;
import com.datingapp.backend.service.StaffActionLog;
import com.datingapp.backend.dto.TwoFactorSetupDTO;
import com.datingapp.backend.dto.TwoFactorStatusDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.BadRequestException;
import com.datingapp.backend.exception.CodedException;
import com.datingapp.backend.exception.InvalidPasswordException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.exception.TooManyLoginAttemptsException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.SecretBox;
import com.datingapp.backend.security.Tokens;
import com.datingapp.backend.security.Totp;
import com.datingapp.backend.security.ratelimit.RateLimitStore;
import com.datingapp.backend.service.CustomUserDetailsService;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.service.TwoFactorService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class TwoFactorServiceImpl implements TwoFactorService {

    private static final int RECOVERY_CODES = 10;
    private static final int RECOVERY_CODE_LENGTH = 10;

    /** Per account, wherever the guesses come from. Only somebody who has the password or a session gets this far. */
    private static final BucketConfiguration GUESSES = BucketConfiguration.builder()
        .addLimit(Bandwidth.builder().capacity(10).refillGreedy(10, Duration.ofMinutes(15)).build()).build();

    private record Stored(String secret, long lastStep, boolean enabled){}

    private final JdbcTemplate jdbc;
    private final SecretBox secretBox;
    private final RateLimitStore rateLimits;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final CustomUserDetailsService accounts;
    private final StaffActionLog staffActions;
    private final Clock clock;

    @Override
    public boolean isEnabled(Role type, Long id){
        return find(type, id, "").map(Stored::enabled).orElse(false);
    }

    @Override
    public TwoFactorStatusDTO status(CustomUserDetails account){
        Integer left = jdbc.queryForObject("SELECT COUNT(*) FROM two_factor_recovery_codes WHERE account_type = ? AND account_id = ?",
            Integer.class, account.getRole().name(), account.getId());
        return new TwoFactorStatusDTO(isEnabled(account.getRole(), account.getId()), account.getRole() != Role.USER, left);
    }

    @Override
    @Transactional
    public TwoFactorSetupDTO begin(CustomUserDetails account){
        String secret = Totp.newSecret();
        // Never replaces a confirmed key: the row changes only while enabled_at is NULL.
        jdbc.update("""
            INSERT INTO two_factor (account_type, account_id, secret) VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE secret = IF(enabled_at IS NULL, VALUES(secret), secret)
            """, account.getRole().name(), account.getId(), secretBox.seal(secret, context(account)));
        if (isEnabled(account.getRole(), account.getId())){
            throw new CodedException(HttpStatus.CONFLICT, "TWO_FACTOR_ALREADY_ON", "Two-step verification is already on.");
        }
        return new TwoFactorSetupDTO(secret, Totp.uri(secret, account.getEmail()));
    }

    @Override
    @Transactional(noRollbackFor = CodedException.class) // the login that called counts the wrong code
    public List<String> enable(CustomUserDetails account, String code){
        limit(account);
        Stored stored = find(account.getRole(), account.getId(), " FOR UPDATE").filter(row -> !row.enabled())
            .orElseThrow(() -> new CodedException(HttpStatus.CONFLICT, "TWO_FACTOR_NOT_STARTED", "Start the set-up again."));
        acceptTotp(account, stored, normalise(code));
        jdbc.update("UPDATE two_factor SET enabled_at = ? WHERE account_type = ? AND account_id = ?",
            LocalDateTime.now(clock), account.getRole().name(), account.getId());
        log.info("Two-step verification turned on for {} {}", account.getRole(), account.getId());
        return newRecoveryCodes(account);
    }

    @Override
    @Transactional(noRollbackFor = CodedException.class) // the login that called counts the wrong code
    public void check(CustomUserDetails account, String code){
        limit(account);
        Stored stored = find(account.getRole(), account.getId(), " FOR UPDATE").filter(Stored::enabled)
            .orElseThrow(() -> new CodedException(HttpStatus.CONFLICT, "TWO_FACTOR_OFF", "Two-step verification is off."));
        String typed = normalise(code);
        if (typed.length() == RECOVERY_CODE_LENGTH){
            int used = jdbc.update("DELETE FROM two_factor_recovery_codes WHERE account_type = ? AND account_id = ? AND code_hash = ?",
                account.getRole().name(), account.getId(), Tokens.sha256(typed));
            if (used == 0){
                throw invalidCode();
            }
            log.info("Recovery code used by {} {}", account.getRole(), account.getId());
            return;
        }
        acceptTotp(account, stored, typed);
    }

    @Override
    @Transactional(noRollbackFor = CodedException.class) // the login that called counts the wrong code
    public List<String> replaceRecoveryCodes(CustomUserDetails account, String code){
        check(account, code);
        return newRecoveryCodes(account);
    }

    @Override
    @Transactional(noRollbackFor = CodedException.class) // the login that called counts the wrong code
    public void disable(CustomUserDetails account, String password, String code){
        if (account.getRole() != Role.USER){
            throw new BadRequestException("Two-step verification is required for staff accounts.");
        }
        String hash = accounts.loadAccount(account.getRole(), account.getId()).map(CustomUserDetails::getPassword).orElse("");
        if (!passwordEncoder.matches(password, hash)){
            throw new InvalidPasswordException("The password is incorrect.");
        }
        check(account, code);
        remove(account.getRole(), account.getId());
        log.info("Two-step verification turned off for {} {}", account.getRole(), account.getId());
    }

    @Override
    @Transactional
    public void remove(Role type, Long id){
        for (String table : List.of("two_factor", "two_factor_recovery_codes", "login_challenges", "known_devices")){
            jdbc.update("DELETE FROM " + table + " WHERE account_type = ? AND account_id = ?", type.name(), id);
        }
    }

    @Override
    @Transactional
    public void reset(CustomUserDetails manager, Role type, Long id){
        if (manager.getRole() == type && manager.getId().equals(id)){
            throw new BadRequestException("Another manager has to reset your own two-step verification.");
        }
        if (accounts.loadAccount(type, id).isEmpty()){
            throw new ResourceNotFoundException("Account not found");
        }
        remove(type, id);
        refreshTokenService.revokeAllForAccount(type, id);
        staffActions.record(StaffActionType.TWO_FACTOR_RESET, type, id);
        log.info("Two-step verification of {} {} reset by manager {}", type, id, manager.getId());
    }

    private void acceptTotp(CustomUserDetails account, Stored stored, String code){
        long step = secretBox.open(stored.secret(), context(account))
            .map(secret -> Totp.matchingStep(secret, code, stored.lastStep(), clock.instant())).orElse(-1L);
        if (step < 0){
            throw invalidCode();
        }
        jdbc.update("UPDATE two_factor SET last_step = ? WHERE account_type = ? AND account_id = ?",
            step, account.getRole().name(), account.getId());
    }

    private List<String> newRecoveryCodes(CustomUserDetails account){
        String type = account.getRole().name();
        jdbc.update("DELETE FROM two_factor_recovery_codes WHERE account_type = ? AND account_id = ?", type, account.getId());
        List<String> codes = Stream.generate(() -> Totp.randomBase32(RECOVERY_CODE_LENGTH)).distinct().limit(RECOVERY_CODES).toList();
        jdbc.batchUpdate("INSERT INTO two_factor_recovery_codes (account_type, account_id, code_hash) VALUES (?, ?, ?)",
            codes.stream().map(code -> new Object[]{type, account.getId(), Tokens.sha256(code)}).toList());
        return codes.stream().map(code -> code.substring(0, 5) + "-" + code.substring(5)).toList();
    }

    private Optional<Stored> find(Role type, Long id, String lock){
        return jdbc.query("SELECT secret, last_step, enabled_at FROM two_factor WHERE account_type = ? AND account_id = ?" + lock,
            (row, n) -> new Stored(row.getString("secret"), row.getLong("last_step"), row.getTimestamp("enabled_at") != null),
            type.name(), id).stream().findFirst();
    }

    private void limit(CustomUserDetails account){
        if (!rateLimits.tryConsume("second-factor:" + context(account), GUESSES)){
            throw new TooManyLoginAttemptsException("Too many codes were tried. Please wait 15 minutes.");
        }
    }

    private static String normalise(String code){
        return code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private static String context(CustomUserDetails account){
        return account.getRole() + ":" + account.getId();
    }

    static CodedException invalidCode(){
        return new CodedException(HttpStatus.BAD_REQUEST, "INVALID_CODE", "That code is not right. Wait for the next one and try again.");
    }
}
