package com.datingapp.backend.service;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.InvalidRefreshTokenException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The refresh-token contract against MySQL with real commits (so not @Transactional): a reused token is
 * refused with INVALID_REFRESH_TOKEN and the revocation of its whole family is committed even though the
 * call failed (noRollbackFor). Deleting the account has the same effect on its next refresh. Two concurrent
 * refreshes with one token cannot both succeed (row lock, Phase 5).
 */
@MySqlIntegrationTest
class RefreshTokenRevocationIT {

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private String email;
    private CustomUserDetails account;

    @BeforeEach
    void createUser(){
        email = "refresh-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        jdbc.update("INSERT INTO users (birth_date, username, email, password, approved, banned, confirmed, personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'not-a-real-hash', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(29.0, 41.0), 4326))",
            email.substring(0, email.indexOf('@')), email);
        Long id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        account = new CustomUserDetails(id, email, "not-a-real-hash", Role.USER, false, 0);
    }

    @AfterEach
    void removeTestData(){
        jdbc.update("DELETE FROM refresh_tokens WHERE subject = ?", email);
        jdbc.update("DELETE FROM users WHERE email = ?", email);
    }

    @Test
    void newTokensAreBoundToTheirAccount(){
        refreshTokenService.create(account);

        assertThat(jdbc.queryForMap("SELECT account_type, account_id FROM refresh_tokens WHERE subject = ?", email))
            .containsEntry("account_type", "USER")
            .containsEntry("account_id", account.getId());
    }

    @Test
    void reusingARotatedTokenRevokesTheWholeFamilyAndTheRevocationIsCommitted(){
        String first = refreshTokenService.create(account);
        String second = refreshTokenService.refresh(first).refreshToken();

        assertThatThrownBy(() -> refreshTokenService.refresh(first))
            .isExactlyInstanceOf(InvalidRefreshTokenException.class);

        assertThat(activeTokens()).as("the family, including the newest token, is revoked").isZero();
        assertThatThrownBy(() -> refreshTokenService.refresh(second))
            .isExactlyInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void aDeletedAccountsTokenIsRefusedTheSameWayAndItsFamilyIsRevoked(){
        String token = refreshTokenService.create(account);
        jdbc.update("DELETE FROM users WHERE email = ?", email);

        assertThatThrownBy(() -> refreshTokenService.refresh(token))
            .isExactlyInstanceOf(InvalidRefreshTokenException.class)
            .hasMessage(InvalidRefreshTokenException.MESSAGE);

        assertThat(activeTokens()).isZero();
    }

    @Test
    void twoConcurrentRefreshesWithOneTokenCannotBothSucceed() throws Exception {
        String token = refreshTokenService.create(account);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> attempt = () -> {
            start.await();
            try{
                refreshTokenService.refresh(token);
                return true;
            } catch (InvalidRefreshTokenException e){
                return false;
            }
        };

        try{
            List<Future<Boolean>> results = new ArrayList<>();
            results.add(pool.submit(attempt));
            results.add(pool.submit(attempt));
            start.countDown();

            int successes = 0;
            for(Future<Boolean> result : results){
                if(result.get(30, TimeUnit.SECONDS)){
                    successes++;
                }
            }

            // The second refresh waits for the first one's lock, then sees the token revoked: that is reuse,
            // so the family (including the token the winner just received) is revoked as well.
            assertThat(successes).isEqualTo(1);
            assertThat(activeTokens()).isZero();
        } finally {
            pool.shutdownNow();
        }
    }

    private long activeTokens(){
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE subject = ? AND revoked = b'0'", Long.class, email);
        return n == null ? 0 : n;
    }
}
