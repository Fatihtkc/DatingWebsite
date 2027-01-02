package com.datingapp.backend.projection;

import java.time.LocalDate;

public interface NearbyUserProjection {

    Long getId();
    String getUsername();
    String getFirstName();
    String getLastName();
    LocalDate getBirthDate();

    String getGender();
    String getBodyType();
    String getRelationshipType();

    String getSmoke();
    String getAlcohol();
    String getDiet();

    String getShorterBio();
    Double getHeight();
    String getLocation();
    String getHobbies();
    String getFavoriteMusic();
    String getWeekendPlans();

    java.time.LocalDateTime getVerifiedAt();

    /** For the order only, never shown. */
    java.time.LocalDateTime getLastActiveAt();
    java.time.LocalDateTime getApprovedAt();

    /** Whole kilometres, rounded up, at least 1 (computed in the query). */
    Long getDistance();
}
