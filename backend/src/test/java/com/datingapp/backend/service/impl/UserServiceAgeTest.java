package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.user.UserCreateDTO;
import com.datingapp.backend.dto.user.UserUpdateDTO;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.EmailVerification;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.EmailVerificationRepository;
import com.datingapp.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Phase 6a (S4): the service enforces 18+ at signup and never lets the date of birth change afterwards. */
@ExtendWith(MockitoExtension.class)
class UserServiceAgeTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 23);
    private static final LocalDate STORED = LocalDate.of(1990, 5, 17);

    @Mock private UserRepository userRepository;
    @Mock private UserMapper userMapper;
    @Mock private EmailVerificationRepository emailVerificationRepository;

    @InjectMocks
    private UserServiceImpl userService;

    @BeforeEach
    void fixTheDate(){
        ReflectionTestUtils.setField(userService, "clock",
            Clock.fixed(TODAY.atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault()));
    }

    @Test
    void signupIsRefusedForSomeoneUnder18EvenWithoutTheDtoCheck(){
        EmailVerification verification = new EmailVerification();
        verification.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        when(emailVerificationRepository.findByEmailForUpdate("minor@example.test")).thenReturn(Optional.of(verification));

        UserCreateDTO dto = new UserCreateDTO();
        dto.setEmail("minor@example.test");
        dto.setBirthDate(TODAY.minusYears(18).plusDays(1));

        assertThatThrownBy(() -> userService.createUser(dto))
            .isInstanceOf(FieldValidationException.class)
            .satisfies(e -> assertThat(((FieldValidationException) e).getField()).isEqualTo("birthDate"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void aProfileUpdateCannotChangeTheDateOfBirth(){
        when(userRepository.findById(5L)).thenReturn(Optional.of(member()));

        UserUpdateDTO dto = update(LocalDate.of(1980, 1, 1));

        assertThatThrownBy(() -> userService.updateUser(5L, dto))
            .isInstanceOf(FieldValidationException.class)
            .hasMessage("Your date of birth can't be changed.");
        verify(userRepository, never()).save(any());
    }

    @Test
    void sendingTheSameDateOrNoneKeepsIt(){
        User member = member();
        when(userRepository.findById(5L)).thenReturn(Optional.of(member));
        when(userRepository.save(member)).thenReturn(member);

        userService.updateUser(5L, update(STORED));
        assertThat(member.getBirthDate()).isEqualTo(STORED);

        userService.updateUser(5L, update(null));
        assertThat(member.getBirthDate()).as("the full overwrite no longer erases it").isEqualTo(STORED);
    }

    private static UserUpdateDTO update(LocalDate birthDate){
        UserUpdateDTO dto = new UserUpdateDTO();
        dto.setFirstName("Ada");
        dto.setGender(Gender.FEMALE);
        dto.setBirthDate(birthDate);
        return dto;
    }

    private static User member(){
        User user = new User();
        user.setId(5L);
        user.setBirthDate(STORED);
        return user;
    }
}
