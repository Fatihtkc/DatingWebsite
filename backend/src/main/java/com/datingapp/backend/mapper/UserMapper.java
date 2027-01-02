package com.datingapp.backend.mapper;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.validation.Ages;
import java.time.Clock;
import java.time.LocalDate;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.dto.user.UserCreateDTO;
import com.datingapp.backend.dto.user.UserProfileDTO;
import com.datingapp.backend.dto.user.UserUpdateDTO;
import com.datingapp.backend.enums.Alcohol;
import com.datingapp.backend.enums.BodyType;
import com.datingapp.backend.enums.Diet;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.enums.Smoking;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.projection.NearbyUserProjection;

import lombok.RequiredArgsConstructor;

import java.util.List;

import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UserMapper {

    private final ImageMapper userImageMapper;
    private final Clock clock;

    private LocalDate today(){
        return LocalDate.now(clock);
    }

    /** Fills everything other members may see; never the date of birth (Phase 6a). */
    private <T extends PublicProfileDTO> T fillPublic(T dto, User user, List<ImageDTO> images){

        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setFirstName(user.getFirstName());
        dto.setLastName(user.getLastName());
        dto.setAge(Ages.ageOrNull(user.getBirthDate(), today()));
        dto.setGender(user.getGender());
        dto.setHeight(user.getHeight());
        dto.setBodyType(user.getBodyType());
        dto.setLocation(user.getLocation());
        dto.setRelationshipType(user.getRelationshipType());
        dto.setAlcohol(user.getAlcohol());
        dto.setSmoke(user.getSmoke());
        dto.setDiet(user.getDiet());
        dto.setShorterBio(user.getShorterBio());
        dto.setHobbies(user.getHobbies());
        dto.setFavoriteMusic(user.getFavoriteMusic());
        dto.setWeekendPlans(user.getWeekendPlans());
        dto.setImages(images);
        return dto;
    }

    private List<ImageDTO> approvedFromEntity(User user){
        if (user.getImages() == null){
            return null;
        }
        return user.getImages().stream().filter(img -> img.getModerationStatus() == ModerationStatus.APPROVED).map(userImageMapper::toDTO).toList();
    }

    /** The full profile, with the date of birth: for the owner and staff only. */
    public UserProfileDTO toDTO(User user){
        UserProfileDTO dto = fillPublic(new UserProfileDTO(), user, approvedFromEntity(user));
        dto.setBirthDate(user.getBirthDate());
        dto.setDeleted(user.isDeleted());
        return dto;
    }

    /** The full profile with preloaded (approved) images: for the owner and staff only. */
    public UserProfileDTO toDTO(User user, List<UserImage> images){
        UserProfileDTO dto = fillPublic(new UserProfileDTO(), user, images.stream().map(userImageMapper::toDTO).toList());
        dto.setBirthDate(user.getBirthDate());
        dto.setDeleted(user.isDeleted());
        return dto;
    }

    /** A member as other members see them: age, no date of birth. */
    public PublicProfileDTO toPublicDTO(User user){
        return fillPublic(new PublicProfileDTO(), user, approvedFromEntity(user));
    }

    /** A member as other members see them, with preloaded (approved) images. */
    public PublicProfileDTO toPublicDTO(User user, List<UserImage> images){
        return fillPublic(new PublicProfileDTO(), user, images.stream().map(userImageMapper::toDTO).toList());
    }

    public UserUpdateDTO toUpdateDTO(User user){

        UserUpdateDTO dto = new UserUpdateDTO();

        dto.setFirstName(user.getFirstName());
        dto.setLastName(user.getLastName());
        dto.setBirthDate(user.getBirthDate());
        dto.setGender(user.getGender());
        dto.setHeight(user.getHeight());
        dto.setBodyType(user.getBodyType());
        dto.setLocation(user.getLocation());
        dto.setRelationshipType(user.getRelationshipType());
        dto.setAlcohol(user.getAlcohol());
        dto.setSmoke(user.getSmoke());
        dto.setDiet(user.getDiet());
        dto.setShorterBio(user.getShorterBio());
        dto.setHobbies(user.getHobbies());
        dto.setFavoriteMusic(user.getFavoriteMusic());
        dto.setWeekendPlans(user.getWeekendPlans());
        dto.setAgePreference(user.getAgePreference());
        dto.setDistancePreference(user.getDistancePreference());

        return dto;
    }

    /** F10: with the member's approved photos (batch-loaded by the caller). */
    public NearbyUserDTO toNearbyDTO(NearbyUserProjection projection, List<UserImage> images){
        NearbyUserDTO dto = toNearbyDTO(projection);
        dto.setImages(images.stream().map(userImageMapper::toDTO).toList());
        return dto;
    }

    public NearbyUserDTO toNearbyDTO(NearbyUserProjection projection){

        NearbyUserDTO dto = new NearbyUserDTO();

        dto.setId(projection.getId());
        dto.setUsername(projection.getUsername());
        dto.setFirstName(projection.getFirstName());
        dto.setLastName(projection.getLastName());
        // The date of birth stays on the server; members see the age only (Phase 6a).
        dto.setAge(Ages.ageOrNull(projection.getBirthDate(), today()));
        dto.setGender(projection.getGender() != null ? Gender.valueOf(projection.getGender()) : null);
        dto.setBodyType(projection.getBodyType() != null ? BodyType.valueOf(projection.getBodyType()) : null);
        dto.setRelationshipType(projection.getRelationshipType() != null ? RelationshipType.valueOf(projection.getRelationshipType()) : null);
        dto.setSmoke(projection.getSmoke() != null ? Smoking.valueOf(projection.getSmoke()) : null);
        dto.setAlcohol(projection.getAlcohol() != null ? Alcohol.valueOf(projection.getAlcohol()): null);
        dto.setDiet(projection.getDiet() != null ? Diet.valueOf(projection.getDiet()): null);
        dto.setShorterBio(projection.getShorterBio());
        dto.setHeight(projection.getHeight());
        dto.setLocation(projection.getLocation());
        dto.setHobbies(projection.getHobbies());
        dto.setFavoriteMusic(projection.getFavoriteMusic());
        dto.setWeekendPlans(projection.getWeekendPlans());
        dto.setDistance(projection.getDistance() != null ? Math.toIntExact(projection.getDistance()) : null);

        return dto;
    }

    public UserAdminDTO toAdminDTO(User user){

        UserAdminDTO dto = new UserAdminDTO();

        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setFirstName(user.getFirstName());
        dto.setLastName(user.getLastName());
        dto.setEmail(user.getEmail());
        // Staff verify ages, so they get both.
        dto.setBirthDate(user.getBirthDate());
        dto.setAge(Ages.ageOrNull(user.getBirthDate(), today()));
        dto.setApproved(user.isApproved());
        dto.setBanned(user.isBanned());
        dto.setBanReason(user.getBanReason());
        dto.setConfirmed(user.isConfirmed());
        dto.setPersonalityScore(user.getPersonalityScore());
        dto.setImages(user.getImages() != null ? user.getImages().stream().map(userImageMapper::toDTO).toList() : null);

        return dto;
    }

    public UserAdminDTO toAdminDTO(User user, List<UserImage> images){
        UserAdminDTO dto = new UserAdminDTO();

        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setFirstName(user.getFirstName());
        dto.setLastName(user.getLastName());
        dto.setEmail(user.getEmail());
        // Staff verify ages, so they get both.
        dto.setBirthDate(user.getBirthDate());
        dto.setAge(Ages.ageOrNull(user.getBirthDate(), today()));
        dto.setApproved(user.isApproved());
        dto.setBanned(user.isBanned());
        dto.setBanReason(user.getBanReason());
        dto.setConfirmed(user.isConfirmed());
        dto.setPersonalityScore(user.getPersonalityScore());

        dto.setImages(images.stream().map(userImageMapper::toDTO).toList());

        return dto;
    }

    public User toEntity(UserProfileDTO dto){

        User user = new User();

        user.setId(dto.getId());
        user.setUsername(dto.getUsername());
        user.setFirstName(dto.getFirstName());
        user.setLastName(dto.getLastName());
        user.setBirthDate(dto.getBirthDate());
        user.setGender(dto.getGender());
        user.setHeight(dto.getHeight());
        user.setBodyType(dto.getBodyType());
        user.setLocation(dto.getLocation());
        user.setRelationshipType(dto.getRelationshipType());
        user.setAlcohol(dto.getAlcohol());
        user.setSmoke(dto.getSmoke());
        user.setDiet(dto.getDiet());
        user.setShorterBio(dto.getShorterBio());
        user.setHobbies(dto.getHobbies());
        user.setFavoriteMusic(dto.getFavoriteMusic());
        user.setWeekendPlans(dto.getWeekendPlans());

        return user;
    }

    public User toEntity(UserUpdateDTO dto){
        User user = new User();

        user.setFirstName(dto.getFirstName());
        user.setLastName(dto.getLastName());
        user.setBirthDate(dto.getBirthDate());
        user.setGender(dto.getGender());
        user.setHeight(dto.getHeight());
        user.setBodyType(dto.getBodyType());
        user.setLocation(dto.getLocation());
        user.setRelationshipType(dto.getRelationshipType());
        user.setAlcohol(dto.getAlcohol());
        user.setSmoke(dto.getSmoke());
        user.setDiet(dto.getDiet());
        user.setShorterBio(dto.getShorterBio());
        user.setHobbies(dto.getHobbies());
        user.setFavoriteMusic(dto.getFavoriteMusic());
        user.setWeekendPlans(dto.getWeekendPlans());
        user.setAgePreference(dto.getAgePreference());
        user.setDistancePreference(dto.getDistancePreference());

        return user;
    }

    public User toEntity(UserCreateDTO dto){

        User user = new User();

        user.setUsername(dto.getUsername());
        user.setFirstName(dto.getFirstName());
        user.setLastName(dto.getLastName());
        user.setEmail(dto.getEmail());
        user.setPassword(dto.getPassword());
        user.setBirthDate(dto.getBirthDate());
        user.setGender(dto.getGender());
        user.setHeight(dto.getHeight());
        user.setBodyType(dto.getBodyType());
        user.setLocation(dto.getLocation());
        user.setRelationshipType(dto.getRelationshipType());
        user.setAlcohol(dto.getAlcohol());
        user.setSmoke(dto.getSmoke());
        user.setDiet(dto.getDiet());
        user.setShorterBio(dto.getShorterBio());
        user.setHobbies(dto.getHobbies());
        user.setFavoriteMusic(dto.getFavoriteMusic());
        user.setWeekendPlans(dto.getWeekendPlans());
        user.setAgePreference(dto.getAgePreference());
        user.setDistancePreference(dto.getDistancePreference());

        return user;
    }

    public User toEntity(UserAdminDTO dto){

        User user = new User();

        user.setId(dto.getId());
        user.setUsername(dto.getUsername());
        user.setFirstName(dto.getFirstName());
        user.setLastName(dto.getLastName());
        user.setEmail(dto.getEmail());
        user.setApproved(dto.isApproved());
        user.setBanned(dto.isBanned());
        user.setConfirmed(dto.isConfirmed());
        user.setPersonalityScore(dto.getPersonalityScore());
        user.setImages(dto.getImages() != null ? dto.getImages().stream().map(userImageMapper::toUserImageEntity).toList() : null);

        return user;
    }

}