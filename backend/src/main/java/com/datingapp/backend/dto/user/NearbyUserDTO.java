package com.datingapp.backend.dto.user;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.enums.Alcohol;
import com.datingapp.backend.enums.BodyType;
import com.datingapp.backend.enums.Diet;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.enums.Smoking;

@Data
@NoArgsConstructor
public class NearbyUserDTO {

    private Long id;
    private String username;
    private String firstName;
    private String lastName;

    /** Completed years (Phase 6a); the date of birth is never sent to other members. */
    private Integer age;
    private Gender gender;

    private Double height;
    private BodyType bodyType;

    private String location;
    /** Whole kilometres, rounded up, at least 1. Never a finer value: see UserRepository.findUsersWithinDistance. */
    private Integer distance;

    private RelationshipType relationshipType;

    private Alcohol alcohol;
    private Smoking smoke;
    private Diet diet;

    private String shorterBio;

    private String hobbies;
    private String favoriteMusic;
    private String weekendPlans;

    /** A moderator compared a live selfie with the photos (V19). */
    private boolean verified;

    private List<ImageDTO> images;
}