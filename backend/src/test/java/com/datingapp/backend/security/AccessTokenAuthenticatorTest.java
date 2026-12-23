package com.datingapp.backend.security;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.CustomUserDetailsService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase 5: an access token is accepted only for the exact account it names (table and id), while that
 * account keeps the same e-mail and token version and is not banned. Uses the real JwtUtil.
 */
@ExtendWith(MockitoExtension.class)
class AccessTokenAuthenticatorTest {

    // The public test fixture from application-test.properties (not a credential).
    private static final String SECRET =
        "dGVzdC1vbmx5LWp3dC1zaWduaW5nLWtleS1OT1QtQS1SRUFMLVNFQ1JFVC1wYWRkaW5nLXRvLTY0LWJ5dGVzLTAxMjM0NTY3ODk=";
    private static final String EMAIL = "staff@example.test";

    @Mock
    private CustomUserDetailsService accounts;

    private JwtUtil jwtUtil;
    private AccessTokenAuthenticator authenticator;

    @BeforeEach
    void setUp(){
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(jwtUtil, "accessTokenTtl", Duration.ofMinutes(15));
        authenticator = new AccessTokenAuthenticator(jwtUtil, accounts);
    }

    @Test
    void acceptsATokenForTheSameAccountAndVersion(){
        CustomUserDetails moderator = account(Role.MODERATOR, 7L, EMAIL, false, 2);
        when(accounts.loadAccount(Role.MODERATOR, 7L)).thenReturn(Optional.of(moderator));

        assertThat(authenticator.authenticate(jwtUtil.generateJwtToken(moderator))).containsSame(moderator);
    }

    @Test
    void loadsFromTheTableTheTokenNamesNeverByEmail(){
        // S3: even if a member now has this e-mail, a moderator token keeps resolving to the moderator.
        CustomUserDetails moderator = account(Role.MODERATOR, 7L, EMAIL, false, 0);
        when(accounts.loadAccount(Role.MODERATOR, 7L)).thenReturn(Optional.of(moderator));

        Optional<CustomUserDetails> result = authenticator.authenticate(jwtUtil.generateJwtToken(moderator));

        assertThat(result).get().extracting(CustomUserDetails::getRole).isEqualTo(Role.MODERATOR);
        verify(accounts, never()).loadUserByUsername(anyString());
    }

    @Test
    void refusesATokenOfAnOlderVersion(){
        String issued = jwtUtil.generateJwtToken(account(Role.USER, 5L, EMAIL, false, 0));
        // The password was changed since: version 1 now.
        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.of(account(Role.USER, 5L, EMAIL, false, 1)));

        assertThat(authenticator.authenticate(issued)).isEmpty();
    }

    @Test
    void refusesATokenAfterAnEmailChange(){
        String issued = jwtUtil.generateJwtToken(account(Role.USER, 5L, EMAIL, false, 0));
        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.of(account(Role.USER, 5L, "new@example.test", false, 0)));

        assertThat(authenticator.authenticate(issued)).isEmpty();
    }

    @Test
    void refusesBannedAndDeletedAccounts(){
        String issued = jwtUtil.generateJwtToken(account(Role.USER, 5L, EMAIL, false, 0));

        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.of(account(Role.USER, 5L, EMAIL, true, 0)));
        assertThat(authenticator.authenticate(issued)).as("banned").isEmpty();

        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.empty());
        assertThat(authenticator.authenticate(issued)).as("deleted").isEmpty();
    }

    @Test
    void refusesTokensFromBeforePhase5AndGarbage(){
        // Correctly signed and unexpired, but without the account claims.
        String oldFormat = Jwts.builder()
            .subject(EMAIL)
            .issuedAt(new Date())
            .expiration(new Date(System.currentTimeMillis() + 60_000))
            .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(SECRET)), Jwts.SIG.HS512)
            .compact();

        assertThat(authenticator.authenticate(oldFormat)).isEmpty();
        assertThat(authenticator.authenticate("not-a-jwt")).isEmpty();
        assertThat(authenticator.authenticate(null)).isEmpty();
        assertThat(authenticator.authenticate("")).isEmpty();
    }

    @Test
    void refusesATokenSignedWithAnotherKey(){
        String forged = Jwts.builder()
            .subject(EMAIL)
            .claim("typ", "MANAGER").claim("aid", 1L).claim("ver", 0)
            .expiration(new Date(System.currentTimeMillis() + 60_000))
            .signWith(Jwts.SIG.HS512.key().build(), Jwts.SIG.HS512)
            .compact();

        assertThat(authenticator.authenticate(forged)).isEmpty();
    }

    @Test
    void refusesAnUnsignedAlgNoneToken(){
        // Phase 10 (jjwt 0.13): a token with "alg":"none" and the right claims must never be accepted.
        String unsigned = Jwts.builder()
            .subject(EMAIL)
            .claim("typ", "MANAGER").claim("aid", 1L).claim("ver", 0)
            .expiration(new Date(System.currentTimeMillis() + 60_000))
            .compact();

        assertThat(unsigned).endsWith(".");
        assertThat(authenticator.authenticate(unsigned)).isEmpty();
    }

    @Test
    void refusesAnExpiredToken(){
        String expired = Jwts.builder()
            .subject(EMAIL)
            .claim("typ", "USER").claim("aid", 5L).claim("ver", 0)
            .issuedAt(new Date(System.currentTimeMillis() - 120_000))
            .expiration(new Date(System.currentTimeMillis() - 60_000))
            .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(SECRET)), Jwts.SIG.HS512)
            .compact();

        assertThat(authenticator.authenticate(expired)).isEmpty();
    }

    @Test
    void aLongLivedSessionStaysValidOnlyWhileItsAccountWouldAcceptItsToken(){
        // Audit 2026-12-22: chat sockets are checked again on SEND, SUBSCRIBE and periodically for frames.
        CustomUserDetails session = account(Role.USER, 5L, EMAIL, false, 2);
        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.of(account(Role.USER, 5L, EMAIL, false, 2)));
        assertThat(authenticator.isStillValid(session)).isTrue();

        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.of(account(Role.USER, 5L, EMAIL, false, 3)));
        assertThat(authenticator.isStillValid(session)).as("password changed or reset").isFalse();
        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.of(account(Role.USER, 5L, EMAIL, true, 2)));
        assertThat(authenticator.isStillValid(session)).as("banned").isFalse();
        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.of(account(Role.USER, 5L, "other@example.test", false, 2)));
        assertThat(authenticator.isStillValid(session)).as("e-mail changed").isFalse();
        when(accounts.loadAccount(Role.USER, 5L)).thenReturn(Optional.empty());
        assertThat(authenticator.isStillValid(session)).as("deleted").isFalse();
        assertThat(authenticator.isStillValid(null)).isFalse();
    }

    private static CustomUserDetails account(Role role, long id, String email, boolean banned, int version){
        return new CustomUserDetails(id, email, "hash", role, banned, version);
    }
}
