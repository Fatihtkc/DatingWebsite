package com.datingapp.backend.service.impl;

import com.datingapp.backend.service.Translations;
import com.datingapp.backend.model.EmailVerification;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.repository.EmailVerificationRepository;
import com.datingapp.backend.repository.UserImageRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.service.AccountEmailService;
import com.datingapp.backend.service.MemberVisibilityService;
import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.validation.Ages;
import com.datingapp.backend.security.EmailNormalizer;
import java.time.Clock;
import java.time.LocalDate;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.InvalidPasswordException;

import lombok.RequiredArgsConstructor;

import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Point;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.user.UserCreateDTO;
import com.datingapp.backend.dto.user.UserProfileDTO;
import com.datingapp.backend.dto.user.UserUpdateDTO;
import com.datingapp.backend.exception.InvalidOtpException;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.service.FileDeletionService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    static final int COORDINATE_DECIMALS = 3;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final RefreshTokenService refreshTokenService;
    private final FileStorageService storage;
    private final UserImageRepository userImageRepository;
    private final JwtUtil jwtUtil;
    private final UserImageService userImageService;
    private final EmailVerificationRepository emailVerificationRepository;
    private final FileDeletionService fileDeletionService;
    private final AccountEmailService accountEmailService;
    private final MemberVisibilityService memberVisibilityService;
    private final com.datingapp.backend.service.AccountDeletionService accountDeletionService;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public Page<UserProfileDTO> getAllUsers(Pageable pageable){
        Page<User> users = userRepository.findByDeletedAtIsNull(pageable); // tombstones are not listed (Phase 8)

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(users.getContent());

        return users.map(user -> userMapper.toDTO(user, imagesByUserId.getOrDefault(user.getId(), List.of())));
    }
    
    @Override
    @Transactional(readOnly = true) // the mapper reads the lazy images collection
    public UserProfileDTO getUserById(Long id){
        User user = userRepository.findById(id).orElseThrow(() -> new UserNotFoundException("User not found with id: " + id));
        return userMapper.toDTO(user);
    }

    @Override
    @Transactional(readOnly = true)
    public PublicProfileDTO getUserById(Long id, Long requesterId){
        // Unapproved, banned or blocked (either way): 404, the same answer as a missing id.
        User user = memberVisibilityService.requireVisible(id, requesterId);

        return userMapper.toPublicDTO(user);
    }

    private User getUserEntityById(Long id){
        return userRepository.findById(id).orElseThrow(() -> new UserNotFoundException("User not found with id: " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PublicProfileDTO> getVisibleProfiles(Long viewerId, Pageable pageable){
        Page<User> users = userRepository.findAllVisibleToMember(viewerId, pageable);

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(users.getContent());

        return users.map(user -> userMapper.toPublicDTO(user, imagesByUserId.getOrDefault(user.getId(), List.of())));
    }

    @Override
    public boolean checkUser(String email, String username){

        // Across users, moderators and managers (S3): a member must never take a staff e-mail. The message does
        // not say which kind of account has it.
        if (accountEmailService.isInUse(email)){
            throw new UniqueConstraintViolationException("Email is already in use");
        }
        if (userRepository.findByUsername(username).isPresent()){
            throw new UniqueConstraintViolationException("Username is already in use");
        }
        return true;

    }

    @Override
    @Transactional 
    public JwtResponseDTO createUser(UserCreateDTO dto){

        String email = EmailNormalizer.normalize(dto.getEmail());
        dto.setEmail(email);

        EmailVerification verification = emailVerificationRepository
            .findByEmailForUpdate(email).orElseThrow(() -> new InvalidOtpException("Email verification is required."));

        if (!verification.getExpiresAt().isAfter(LocalDateTime.now())) {
            emailVerificationRepository.delete(verification);

            throw new InvalidOtpException("Email verification has expired.");
        }

        // S4: the DTO's @Adult already refuses this; checked again so no other caller can skip it.
        if (!Ages.isAdultBirthDate(dto.getBirthDate(), LocalDate.now(clock))){
            throw new FieldValidationException("birthDate", "You must be at least 18 years old.");
        }

        User createdUser = userMapper.toEntity(dto);

        checkUser(createdUser.getEmail(), createdUser.getUsername());

        createdUser.setPassword(passwordEncoder.encode(createdUser.getPassword()));

        createdUser.setLocationPoint(createLocationPoint(dto.getLongitude(), dto.getLatitude()));

        createdUser.setCreatedAt(java.time.LocalDateTime.now(clock));
        createdUser.setLanguage(Translations.requested());
        userRepository.save(createdUser);

        // Claims the address in account_emails in this transaction: a concurrent signup or staff hire with the
        // same address (any table) waits here and then fails with 409 (Phase 6b).
        accountEmailService.register(createdUser.getEmail(), Role.USER, createdUser.getId());

        CustomUserDetails userDetails = new CustomUserDetails(
            createdUser.getId(), createdUser.getEmail(), createdUser.getPassword(), Role.USER, false, createdUser.getTokenVersion());

        String jwt = jwtUtil.generateJwtToken(userDetails);
        String refreshToken = refreshTokenService.create(userDetails);

        emailVerificationRepository.delete(verification);

        return new JwtResponseDTO(createdUser.getId(), createdUser.getUsername(), jwt, refreshToken, createdUser.getRole());
    }
    

    @Override
    public UserProfileDTO updateUser(Long id, UserUpdateDTO dto){

        User existingUser = getUserEntityById(id);

        existingUser.setFirstName(dto.getFirstName());
        existingUser.setLastName(dto.getLastName());
        // The date of birth is fixed at signup (Phase 6a). Sending it back unchanged, or leaving it out, keeps it;
        // anything else is refused, so the full-overwrite contract cannot be used to change an age.
        if (dto.getBirthDate() != null && !dto.getBirthDate().equals(existingUser.getBirthDate())){
            throw new FieldValidationException("birthDate", "Your date of birth can't be changed.");
        }
        existingUser.setGender(dto.getGender());

        existingUser.setHeight(dto.getHeight());
        existingUser.setBodyType(dto.getBodyType());

        existingUser.setLocation(dto.getLocation());

        existingUser.setRelationshipType(dto.getRelationshipType());

        existingUser.setSmoke(dto.getSmoke());
        existingUser.setAlcohol(dto.getAlcohol());

        existingUser.setShorterBio(dto.getShorterBio());

        existingUser.setDiet(dto.getDiet());
        existingUser.setHobbies(dto.getHobbies());
        existingUser.setFavoriteMusic(dto.getFavoriteMusic());
        existingUser.setWeekendPlans(dto.getWeekendPlans());

        User updatedUser = userRepository.save(existingUser);

        return userMapper.toDTO(updatedUser);
    }


    @Override
    @Transactional
    public void updateLocation(Long userId, double latitude, double longitude){
        User user = getUserEntityById(userId);
        user.setLocationPoint(createLocationPoint(longitude, latitude));
        userRepository.save(user);
    }


    @Override
    @Transactional
    public JwtResponseDTO changeOwnPassword(Long id, String currentPassword, String newPassword){
        User user = getUserEntityById(id);

        if(!passwordEncoder.matches(currentPassword, user.getPassword())){
            throw new InvalidPasswordException("The current password is incorrect.");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        // Every existing session ends: access tokens through the version, refresh tokens by revocation...
        user.incrementTokenVersion();
        userRepository.save(user);
        refreshTokenService.revokeAllForAccount(Role.USER, user.getId());

        // ...and this device gets a fresh pair, so the person who just changed it stays signed in here.
        CustomUserDetails account = new CustomUserDetails(
            user.getId(), user.getEmail(), user.getPassword(), Role.USER, user.isBanned(), user.getTokenVersion());

        return new JwtResponseDTO(user.getId(), user.getUsername(), jwtUtil.generateJwtToken(account), refreshTokenService.create(account), Role.USER);
    }


    @Override
    @Transactional
    public UserProfileDTO updateUserImages(Long id, List<UserImage> images){
        User existingUser = getUserEntityById(id);

        existingUser.getImages().clear();
        if (images != null){
            for (UserImage img : images){
                img.setUser(existingUser);
                existingUser.getImages().add(img);
            }
        }

        User saved = userRepository.save(existingUser);
        return userMapper.toDTO(saved);
    }


    @Override
    public void deleteUser(Long id, String password){
        // Phase 8: a tombstone instead of a hard delete; the whole job (one transaction) lives there.
        accountDeletionService.deleteAccount(id, password);
    }

    private Point createLocationPoint(double longitude, double latitude){
        if(!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180){
            throw new IllegalArgumentException("Invalid coordinates.");
        }

        GeometryFactory geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);

        return geometryFactory.createPoint(new Coordinate(roundCoordinate(longitude), roundCoordinate(latitude)));
    }

    /** Every stored location is rounded to 3 decimal places (about 110 m): the exact position is never kept. */
    static double roundCoordinate(double value){
        return BigDecimal.valueOf(value).setScale(COORDINATE_DECIMALS, RoundingMode.HALF_UP).doubleValue();
    }
}
