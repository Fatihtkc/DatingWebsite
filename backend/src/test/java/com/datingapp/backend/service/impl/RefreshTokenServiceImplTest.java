package com.datingapp.backend.service.impl;

import org.springframework.context.ApplicationEventPublisher;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.InvalidRefreshTokenException;
import com.datingapp.backend.model.RefreshToken;
import com.datingapp.backend.repository.RefreshTokenRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.CustomUserDetailsService;
import com.datingapp.backend.service.RefreshTokenService.AuthTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Phases 4 and 5: every refused refresh is the same InvalidRefreshTokenException with the same message; the
 * dangerous cases revoke the whole family; the token row is read with a lock; and the account is always the
 * one the token was bound to (table and id), never resolved by e-mail.
 */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceImplTest {

    private static final String SUBJECT = "member@example.test";

    @Mock private RefreshTokenRepository repository;
    @Mock private JwtUtil jwtUtil;
    @Mock private CustomUserDetailsService userDetailsService;
    @Mock private ApplicationEventPublisher events;

    @InjectMocks
    private RefreshTokenServiceImpl service;

    @BeforeEach
    void ttl(){
        ReflectionTestUtils.setField(service, "refreshTokenTtl", Duration.ofDays(7));
    }

    @Test
    void unknownToken(){
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.empty());

        assertRefused();
        verify(repository, never()).revokeFamily(anyString());
    }

    @Test
    void reusedTokenRevokesTheFamily(){
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(stored(true, 1)));

        assertRefused();
        verify(repository).revokeFamily("family-1");
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void expiredToken(){
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(stored(false, -1)));

        assertRefused();
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void aTokenFromBeforePhase5IsNotResolvedByEmail(){
        RefreshToken unbound = stored(false, 1);
        unbound.setAccountType(null);
        unbound.setAccountId(null);
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(unbound));

        assertRefused();
        verify(repository).revokeFamily("family-1");
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void deletedAccountRevokesTheFamily(){
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(stored(false, 1)));
        when(userDetailsService.loadAccount(Role.MODERATOR, 7L)).thenReturn(Optional.empty());

        assertRefused();
        verify(repository).revokeFamily("family-1");
    }

    @Test
    void changedEmailRevokesTheFamily(){
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(stored(false, 1)));
        when(userDetailsService.loadAccount(Role.MODERATOR, 7L))
            .thenReturn(Optional.of(new CustomUserDetails(7L, "renamed@example.test", "hash", Role.MODERATOR, false, 0)));

        assertRefused();
        verify(repository).revokeFamily("family-1");
    }

    @Test
    void lockedAccountRevokesTheFamily(){
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(stored(false, 1)));
        when(userDetailsService.loadAccount(Role.MODERATOR, 7L))
            .thenReturn(Optional.of(new CustomUserDetails(7L, SUBJECT, "hash", Role.MODERATOR, true, 0)));

        assertRefused();
        verify(repository).revokeFamily("family-1");
        verify(repository, never()).save(any());
    }

    @Test
    void aGoodTokenRotatesWithinItsFamilyAndStaysBoundToTheSameAccount(){
        RefreshToken current = stored(false, 1);
        CustomUserDetails account = new CustomUserDetails(7L, SUBJECT, "hash", Role.MODERATOR, false, 3);
        when(repository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(current));
        when(userDetailsService.loadAccount(Role.MODERATOR, 7L)).thenReturn(Optional.of(account));
        when(jwtUtil.generateJwtToken(account)).thenReturn("access");

        AuthTokens tokens = service.refresh("raw-token");

        assertThat(tokens.id()).isEqualTo(7L);
        assertThat(tokens.role()).isEqualTo(Role.MODERATOR);
        assertThat(tokens.accessToken()).isEqualTo("access");
        assertThat(current.isRevoked()).isTrue();

        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository, org.mockito.Mockito.times(2)).save(saved.capture());
        RefreshToken issued = saved.getAllValues().get(1);
        assertThat(issued.getFamilyId()).isEqualTo("family-1");
        assertThat(issued.getAccountType()).isEqualTo(Role.MODERATOR);
        assertThat(issued.getAccountId()).isEqualTo(7L);
        assertThat(issued.getSubject()).isEqualTo(SUBJECT);
        verify(userDetailsService, never()).loadUserByUsername(anyString());
    }

    @Test
    void theRevocationsSurviveTheFailedCall() throws Exception {
        // Without noRollbackFor on the exception actually thrown, the family revocation would be rolled back
        // together with the failed refresh. RefreshTokenRevocationIT checks the same against MySQL.
        Transactional tx = RefreshTokenServiceImpl.class.getMethod("refresh", String.class).getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.noRollbackFor()).contains(InvalidRefreshTokenException.class);
    }

    private void assertRefused(){
        assertThatThrownBy(() -> service.refresh("raw-token"))
            .isExactlyInstanceOf(InvalidRefreshTokenException.class)
            .hasMessage(InvalidRefreshTokenException.MESSAGE);
    }

    private static RefreshToken stored(boolean revoked, int daysToExpiry){
        RefreshToken token = new RefreshToken();
        token.setId(11L);
        token.setTokenHash("hash");
        token.setSubject(SUBJECT);
        token.setFamilyId("family-1");
        token.setAccountType(Role.MODERATOR);
        token.setAccountId(7L);
        token.setRevoked(revoked);
        token.setExpiryDate(LocalDateTime.now().plusDays(daysToExpiry));
        return token;
    }
}
