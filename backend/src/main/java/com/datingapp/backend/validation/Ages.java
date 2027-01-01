package com.datingapp.backend.validation;

import java.time.LocalDate;
import java.time.Period;

/** Age arithmetic shared by validation, mappers and migrations' tests (Phase 6a). */
public final class Ages {

    public static final int MINIMUM_AGE = 18;
    public static final int MAXIMUM_AGE = 120;

    private Ages(){}

    /**
     * Completed years between birth and today, as people count them: the age goes up on the birthday itself.
     * Someone born on 29 February turns a year older on 1 March in non-leap years (java.time's rule).
     */
    public static int ageOn(LocalDate birthDate, LocalDate today){
        return Period.between(birthDate, today).getYears();
    }

    /** Null-safe variant for DTOs. */
    public static Integer ageOrNull(LocalDate birthDate, LocalDate today){
        return birthDate == null ? null : ageOn(birthDate, today);
    }

    public static boolean isAdultBirthDate(LocalDate birthDate, LocalDate today){
        if(birthDate == null || birthDate.isAfter(today)){
            return false;
        }
        int age = ageOn(birthDate, today);
        return age >= MINIMUM_AGE && age <= MAXIMUM_AGE;
    }
}
