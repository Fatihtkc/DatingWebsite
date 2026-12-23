package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.Manager;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.AccountEmailRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.model.AccountEmail;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/** Phase 5 (S3): one e-mail, one account, across the three account tables. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AccountEmailServiceImplTest {

    private static final String EMAIL = "taken@example.test";

    @Mock private UserRepository userRepository;
    @Mock private ModeratorRepository moderatorRepository;
    @Mock private ManagerRepository managerRepository;
    @Mock private AccountEmailRepository accountEmailRepository;

    @InjectMocks
    private AccountEmailServiceImpl service;

    @Test
    void freeEverywhere(){
        nobodyHasIt();
        assertThat(service.isInUse(EMAIL)).isFalse();
    }

    @Test
    void aStaffEmailIsTakenForMembersAndViceVersa(){
        nobodyHasIt();
        when(moderatorRepository.findFirstByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(moderator(3L)));
        assertThat(service.isInUse(EMAIL)).as("moderator has it").isTrue();

        nobodyHasIt();
        when(managerRepository.findFirstByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(manager(4L)));
        assertThat(service.isInUse(EMAIL)).as("manager has it").isTrue();

        nobodyHasIt();
        when(userRepository.findFirstByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user(5L)));
        assertThat(service.isInUseByAnotherAccount(EMAIL, Role.MODERATOR, 5L))
            .as("a member with id 5 is another account than moderator 5").isTrue();
    }

    @Test
    void anAccountKeepingItsOwnEmailIsNotAConflict(){
        nobodyHasIt();
        when(moderatorRepository.findFirstByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(moderator(3L)));

        assertThat(service.isInUseByAnotherAccount(EMAIL, Role.MODERATOR, 3L)).isFalse();
        assertThat(service.isInUseByAnotherAccount(EMAIL, Role.MODERATOR, 9L)).isTrue();
    }

    @Test
    void comparesWithoutSurroundingSpaces(){
        nobodyHasIt();
        when(userRepository.findFirstByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user(5L)));

        assertThat(service.isInUse("  " + EMAIL + " ")).isTrue();
        assertThat(service.isInUse(" ")).isFalse();
        assertThat(service.isInUse(null)).isFalse();
    }

    // ------------------------------------------------------------------ registry (Phase 6b)

    @Test
    void theRegistryAloneIsEnoughToSeeAnAddressAsTaken(){
        nobodyHasIt();
        when(accountEmailRepository.findById(EMAIL)).thenReturn(Optional.of(new AccountEmail(EMAIL, Role.MANAGER, 4L)));

        assertThat(service.isInUse(" TAKEN@Example.test")).isTrue();
        assertThat(service.isInUseByAnotherAccount(EMAIL, Role.MANAGER, 4L)).as("its own row").isFalse();
    }

    @Test
    void registerStoresTheNormalisedAddress(){
        when(accountEmailRepository.existsById(EMAIL)).thenReturn(false);

        service.register("  Taken@EXAMPLE.test ", Role.USER, 5L);

        org.mockito.ArgumentCaptor<AccountEmail> saved = org.mockito.ArgumentCaptor.forClass(AccountEmail.class);
        org.mockito.Mockito.verify(accountEmailRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo(EMAIL);
        assertThat(saved.getValue().isNew()).as("always an INSERT, never a merge").isTrue();
    }

    @Test
    void aTakenOrRacedAddressIs409(){
        when(accountEmailRepository.existsById(EMAIL)).thenReturn(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.register(EMAIL, Role.USER, 5L))
            .isInstanceOf(UniqueConstraintViolationException.class);

        // The race: both checks passed, the database refuses the second insert.
        when(accountEmailRepository.existsById(EMAIL)).thenReturn(false);
        when(accountEmailRepository.saveAndFlush(org.mockito.ArgumentMatchers.any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.register(EMAIL, Role.MODERATOR, 3L))
            .isInstanceOf(UniqueConstraintViolationException.class)
            .hasMessage("Email is already in use");
    }

    @Test
    void changingToTheSameAddressDoesNothing(){
        when(accountEmailRepository.findByAccountTypeAndAccountId(Role.MODERATOR, 3L))
            .thenReturn(Optional.of(new AccountEmail(EMAIL, Role.MODERATOR, 3L)));

        service.change(Role.MODERATOR, 3L, " Taken@Example.TEST ");

        org.mockito.Mockito.verify(accountEmailRepository, org.mockito.Mockito.never()).saveAndFlush(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(accountEmailRepository, org.mockito.Mockito.never()).delete(org.mockito.ArgumentMatchers.any());
    }

    private void nobodyHasIt(){
        when(accountEmailRepository.findById(anyString())).thenReturn(Optional.empty());
        when(userRepository.findFirstByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(moderatorRepository.findFirstByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(managerRepository.findFirstByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
    }

    private static User user(long id){
        User user = new User();
        user.setId(id);
        return user;
    }

    private static Moderator moderator(long id){
        Moderator moderator = new Moderator();
        moderator.setId(id);
        return moderator;
    }

    private static Manager manager(long id){
        Manager manager = new Manager();
        manager.setId(id);
        return manager;
    }
}
