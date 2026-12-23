package com.datingapp.backend.validation;

import com.datingapp.backend.dto.user.UserCreateDTO;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Phase 6a: completed years as people count them, and the 18+ rule (root issue S4). */
class AgesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 23);

    @Test
    void theAgeGoesUpOnTheBirthdayItself(){
        assertThat(Ages.ageOn(LocalDate.of(2008, 11, 24), TODAY)).isEqualTo(17);
        assertThat(Ages.ageOn(LocalDate.of(2008, 11, 23), TODAY)).isEqualTo(18);
        assertThat(Ages.ageOn(LocalDate.of(2008, 11, 22), TODAY)).isEqualTo(18);
    }

    @Test
    void someoneBornOn29FebruaryAgesOn1MarchInOtherYears(){
        LocalDate leapling = LocalDate.of(2008, 2, 29);
        assertThat(Ages.ageOn(leapling, LocalDate.of(2026, 2, 28))).isEqualTo(17);
        assertThat(Ages.ageOn(leapling, LocalDate.of(2026, 3, 1))).isEqualTo(18);
        assertThat(Ages.ageOn(leapling, LocalDate.of(2028, 2, 29))).isEqualTo(20);
    }

    @Test
    void adultMeans18To120YearsAgoAndNeverMissingOrInTheFuture(){
        assertThat(Ages.isAdultBirthDate(LocalDate.of(2008, 11, 23), TODAY)).as("18 today").isTrue();
        assertThat(Ages.isAdultBirthDate(LocalDate.of(2008, 11, 24), TODAY)).as("18 tomorrow").isFalse();
        assertThat(Ages.isAdultBirthDate(LocalDate.of(1906, 11, 24), TODAY)).as("120").isTrue();
        assertThat(Ages.isAdultBirthDate(LocalDate.of(1905, 11, 23), TODAY)).as("121").isFalse();
        assertThat(Ages.isAdultBirthDate(TODAY.plusDays(1), TODAY)).as("future").isFalse();
        assertThat(Ages.isAdultBirthDate(null, TODAY)).as("missing").isFalse();
        assertThat(Ages.ageOrNull(null, TODAY)).isNull();
    }

    @Test
    void theSignupDtoRequiresAnAdultDateOfBirth(){
        // Outside Spring the validator uses the system clock, so the dates are relative to today.
        try (var factory = Validation.buildDefaultValidatorFactory()){
            Validator validator = factory.getValidator();
            LocalDate today = LocalDate.now();

            assertThat(birthDateViolations(validator, today.minusYears(18))).isEmpty();
            assertThat(birthDateViolations(validator, today.minusYears(18).plusDays(1)))
                .extracting(ConstraintViolation::getMessage).containsExactly("You must be at least 18 years old.");
            assertThat(birthDateViolations(validator, null)).hasSize(1);
        }
    }

    private static Set<ConstraintViolation<UserCreateDTO>> birthDateViolations(Validator validator, LocalDate birthDate){
        UserCreateDTO dto = new UserCreateDTO();
        dto.setBirthDate(birthDate);
        return validator.validateProperty(dto, "birthDate");
    }
}
