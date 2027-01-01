package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.Token;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.TokenRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    @Mock
    private TokenRepository tokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private com.datingapp.backend.repository.ModeratorRepository moderatorRepository;

    @Mock
    private com.datingapp.backend.repository.ManagerRepository managerRepository;

    @Mock
    private com.datingapp.backend.repository.AccountEmailRepository accountEmailRepository;

    @InjectMocks
    private TokenServiceImpl tokenService;

    @Test
    void shouldRejectReusingPasswordResetToken(){
        User user = new User();
        user.setId(42L);
        user.setEmail("member@example.test");

        Token stored = new Token();
        stored.setUser(user);
        stored.setType(Token.TokenType.PASSWORD_RESET);
        stored.setExpiryDate(LocalDateTime.now().plusMinutes(15));

        // Simulates the token row: present until the service deletes it.
        AtomicReference<Token> row = new AtomicReference<>(stored);
        when(tokenRepository.findByHashTokenAndTypeForUpdate(anyString(), eq(Token.TokenType.PASSWORD_RESET)))
            .thenAnswer(invocation -> Optional.ofNullable(row.get()));
        doAnswer(invocation -> { row.set(null); return null; }).when(tokenRepository).delete(stored);
        when(passwordEncoder.encode("NewSecurePassword123")).thenReturn("encoded");

        tokenService.resetPassword("test-reset-token", "NewSecurePassword123");

        assertThat(user.getPassword()).isEqualTo("encoded");
        // Phase 5: every session of exactly this account ends (refresh tokens by account, access tokens by version).
        verify(refreshTokenService).revokeAllForAccount(Role.USER, 42L);
        assertThat(user.getTokenVersion()).isEqualTo(1);
        verify(tokenRepository).delete(stored);

        assertThrows(IllegalArgumentException.class,
            () -> tokenService.resetPassword("test-reset-token", "AnotherPassword123"));
        verify(passwordEncoder, times(1)).encode(anyString());
    }

    @Test
    void aStaffTokenResetsExactlyThatStaffAccountAndEndsItsSessions(){
        com.datingapp.backend.model.Moderator moderator = new com.datingapp.backend.model.Moderator();
        moderator.setId(42L); // the same number as the member above: the table decides
        Token stored = new Token();
        stored.setAccountType(Role.MODERATOR);
        stored.setAccountId(42L);
        stored.setType(Token.TokenType.PASSWORD_RESET);
        stored.setExpiryDate(LocalDateTime.now().plusMinutes(15));
        when(tokenRepository.findByHashTokenAndTypeForUpdate(anyString(), eq(Token.TokenType.PASSWORD_RESET))).thenReturn(Optional.of(stored));
        when(moderatorRepository.findById(42L)).thenReturn(Optional.of(moderator));
        when(passwordEncoder.encode("NewSecurePassword123")).thenReturn("encoded");

        tokenService.resetPassword("staff-token", "NewSecurePassword123");

        assertThat(moderator.getPassword()).isEqualTo("encoded");
        assertThat(moderator.getTokenVersion()).isEqualTo(1);
        verify(refreshTokenService).revokeAllForAccount(Role.MODERATOR, 42L);
        verify(tokenRepository).deleteByAccount(Role.MODERATOR, 42L);
        verify(userRepository, never()).save(any());
    }

    @Test
    void aResetTokenIsStoredOnlyForAnExistingAccountOfAnyKind(){
        when(accountEmailRepository.findById("mgr@example.test"))
            .thenReturn(Optional.of(new com.datingapp.backend.model.AccountEmail("mgr@example.test", Role.MANAGER, 5L)));
        when(managerRepository.existsById(5L)).thenReturn(true);
        when(accountEmailRepository.findById("nobody@example.test")).thenReturn(Optional.empty());
        User deleted = new User();
        deleted.setId(6L);
        deleted.setDeletedAt(LocalDateTime.now());
        when(accountEmailRepository.findById("gone@example.test"))
            .thenReturn(Optional.of(new com.datingapp.backend.model.AccountEmail("gone@example.test", Role.USER, 6L)));
        when(userRepository.findById(6L)).thenReturn(Optional.of(deleted));

        assertThat(tokenService.createPasswordResetToken("mgr@example.test", "t1", java.time.Duration.ofMinutes(15))).isTrue();
        assertThat(tokenService.createPasswordResetToken("nobody@example.test", "t2", java.time.Duration.ofMinutes(15))).isFalse();
        assertThat(tokenService.createPasswordResetToken("gone@example.test", "t3", java.time.Duration.ofMinutes(15))).isFalse();

        org.mockito.ArgumentCaptor<Token> saved = org.mockito.ArgumentCaptor.forClass(Token.class);
        verify(tokenRepository, times(1)).save(saved.capture());
        assertThat(saved.getValue().getAccountType()).isEqualTo(Role.MANAGER);
        assertThat(saved.getValue().getAccountId()).isEqualTo(5L);
        assertThat(saved.getValue().getUser()).as("a staff token has no member").isNull();
        assertThat(saved.getValue().getHashToken()).as("only the hash is stored").isNotEqualTo("t1").hasSize(64);
    }

    @Test
    void shouldRejectExpiredPasswordResetToken(){
        User user = new User();
        user.setId(42L);
        user.setEmail("member@example.test");

        Token expired = new Token();
        expired.setUser(user);
        expired.setType(Token.TokenType.PASSWORD_RESET);
        expired.setExpiryDate(LocalDateTime.now().minusMinutes(1));

        when(tokenRepository.findByHashTokenAndTypeForUpdate(anyString(), eq(Token.TokenType.PASSWORD_RESET)))
            .thenReturn(Optional.of(expired));

        assertThrows(IllegalArgumentException.class,
            () -> tokenService.resetPassword("expired-token", "NewSecurePassword123"));

        verify(userRepository, never()).save(any());
        verify(refreshTokenService, never()).revokeAllForAccount(any(), any());
    }
}
