package com.datingapp.backend.dto.user;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.enums.Alcohol;
import com.datingapp.backend.enums.BodyType;
import com.datingapp.backend.enums.Diet;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.enums.Smoking;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * A member as other members see them (Phase 6a): the age in completed years, never the date of birth.
 * Used for profiles, likes, matches, blocks and /profiles. The owner and staff get {@link UserProfileDTO},
 * which adds the date of birth.
 */
@Getter
@Setter
@NoArgsConstructor
public class PublicProfileDTO {

    private Long id;
    private String username;
    private String firstName;
    private String lastName;
    /** Completed years today (server clock); recomputed on every read, so it goes up on the birthday. */
    private Integer age;
    private Gender gender;
    private Double height;
    private BodyType bodyType;
    private String location;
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
