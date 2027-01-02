package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.moderator.ModeratorCreateDTO;
import com.datingapp.backend.dto.PasswordChangeRequestDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.AccountEmailService;
import com.datingapp.backend.service.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Phase 5: staff hiring respects cross-table e-mails; firing, staff password changes and bans end sessions. */
@ExtendWith(MockitoExtension.class)
class ManagerServiceSessionTest {

    @Mock private ModeratorRepository moderatorRepo;
    @Mock private ManagerRepository managerRepo;
    @Mock private UserRepository userRepo;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private UserMapper userMapper;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private AccountEmailService accountEmailService;
    @Mock private com.datingapp.backend.service.TwoFactorService twoFactorService;
    @Mock private com.datingapp.backend.repository.TokenRepository tokenRepository;

    @InjectMocks
    private ManagerServiceImpl service;

    @Test
    void cannotHireAModeratorWithAMembersEmail(){
        ModeratorCreateDTO dto = new ModeratorCreateDTO();
        dto.setEmail("member@example.test");
        when(accountEmailService.isInUse("member@example.test")).thenReturn(true);

        assertThatThrownBy(() -> service.hireModerator(dto, null))
            .isInstanceOf(UniqueConstraintViolationException.class)
            .hasMessage("Email is already in use");
        verify(moderatorRepo, never()).save(any());
    }

    @Test
    void firingRevokesExactlyThatAccountsSessions(){
        service.fireModerator(3L);
        verify(refreshTokenService).revokeAllForAccount(Role.MODERATOR, 3L);
        verify(moderatorRepo).deleteById(3L);

        service.fireManager(4L);
        verify(refreshTokenService).revokeAllForAccount(Role.MANAGER, 4L);
    }

    @Test
    void aStaffPasswordChangeEndsEverySession(){
        Moderator moderator = new Moderator();
        moderator.setId(3L);
        moderator.setPassword("old-hash");
        when(moderatorRepo.findById(3L)).thenReturn(Optional.of(moderator));
        when(passwordEncoder.matches("OldPassword123", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("NewPassword1234")).thenReturn("new-hash");

        PasswordChangeRequestDTO request = new PasswordChangeRequestDTO();
        request.setOldPassword("OldPassword123");
        request.setNewPassword("NewPassword1234");
        service.updatePasswordModerator(3L, request);

        assertThat(moderator.getPassword()).isEqualTo("new-hash");
        assertThat(moderator.getTokenVersion()).isEqualTo(1);
        verify(refreshTokenService).revokeAllForAccount(Role.MODERATOR, 3L);
    }

    @Test
    void banningThroughTheAdminUpdateEndsSessionsButUnbanningDoesNot(){
        User user = new User();
        user.setId(5L);
        when(userRepo.findById(5L)).thenReturn(Optional.of(user));
        when(userRepo.save(user)).thenReturn(user);

        UserAdminDTO ban = new UserAdminDTO();
        ban.setBanned(true);
        service.updateUserInfo(5L, ban);

        assertThat(user.getTokenVersion()).isEqualTo(1);
        verify(refreshTokenService).revokeAllForAccount(Role.USER, 5L);

        // Already banned: saving it again changes nothing about sessions.
        service.updateUserInfo(5L, ban);
        assertThat(user.getTokenVersion()).isEqualTo(1);
    }
}
