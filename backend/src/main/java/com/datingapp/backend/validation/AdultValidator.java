package com.datingapp.backend.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Clock;
import java.time.LocalDate;

/** Spring injects the application Clock; outside Spring (plain unit tests) the system clock is used. */
public class AdultValidator implements ConstraintValidator<Adult, LocalDate> {

    private Clock clock = Clock.systemDefaultZone();

    @Autowired(required = false)
    void setClock(Clock clock){
        if(clock != null){
            this.clock = clock;
        }
    }

    @Override
    public boolean isValid(LocalDate birthDate, ConstraintValidatorContext context){
        return Ages.isAdultBirthDate(birthDate, LocalDate.now(clock));
    }
}
