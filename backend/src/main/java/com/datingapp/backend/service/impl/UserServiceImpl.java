package com.datingapp.backend.service.impl;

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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.user.NearbyUserDTO;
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
import com.datingapp.backend.records.BoundingBox;
import com.datingapp.backend.records.NearbyFilter;
import com.datingapp.backend.service.FileDeletionService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    static final int MIN_NEARBY_DISTANCE_KM = 1;
    static final int MAX_NEARBY_DISTANCE_KM = 100;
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
        existingUser.setAgePreference(dto.getAgePreference());
        existingUser.setDistancePreference(dto.getDistancePreference());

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
    @Transactional(readOnly = true)
    public Page<NearbyUserDTO> getNearbyUsers(Long requesterId, int distanceKm, NearbyFilter filter, Pageable pageable){

        if(distanceKm < MIN_NEARBY_DISTANCE_KM || distanceKm > MAX_NEARBY_DISTANCE_KM){
            throw new IllegalArgumentException("Invalid distance.");
        }

        NearbyFilter applied = filter != null ? filter : NearbyFilter.NONE;
        checkAge(applied.minAge(), "minAge");
        checkAge(applied.maxAge(), "maxAge");
        if(applied.minAge() != null && applied.maxAge() != null && applied.minAge() > applied.maxAge()){
            throw new FieldValidationException("minAge", "The minimum age cannot be above the maximum age.");
        }

        // The centre is always the caller's own stored location, never a client-supplied point, so nobody
        // can measure distances from arbitrary places (triangulation).
        Point centre = getUserEntityById(requesterId).getLocationPoint();
        double latitude = centre.getY();
        double longitude = centre.getX();

        BoundingBox bounds = calculateBoundingBox(latitude, longitude, distanceKm);

        // Only page and size are honoured: a client-chosen sort could order results by the exact distance.
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());

        // Completed years: age A means born in (today - (A + 1) years, today - A years]. Without a bound, a
        // sentinel date that every stored birth date passes (they are 18 to 120 years ago, V4).
        LocalDate bornOnOrBefore = applied.minAge() != null ? LocalDate.now(clock).minusYears(applied.minAge()) : NO_UPPER_BIRTH_DATE;
        LocalDate bornAfter = applied.maxAge() != null ? LocalDate.now(clock).minusYears(applied.maxAge() + 1L) : NO_LOWER_BIRTH_DATE;

        Page<com.datingapp.backend.projection.NearbyUserProjection> page = userRepository.findUsersWithinDistance(
            requesterId, latitude, longitude, distanceKm, bounds.minLatitude(), bounds.maxLatitude(), bounds.minLongitude()
            ,bounds.maxLongitude(), bounds.crossesAntimeridian(), bounds.allLongitudes(),
            applied.gender() != null ? applied.gender().name() : "",
            applied.relationshipType() != null ? applied.relationshipType().name() : "",
            bornOnOrBefore, bornAfter, unsorted
        );

        if(page.isEmpty()){
            return page.map(userMapper::toNearbyDTO);
        }

        // F10: the cards show photos; one batch query for the page (no N+1).
        Map<Long, List<UserImage>> images = userImageService.loadApprovedImagesByUserIds(
            page.getContent().stream().map(com.datingapp.backend.projection.NearbyUserProjection::getId).toList());

        return page.map(projection -> userMapper.toNearbyDTO(projection, images.getOrDefault(projection.getId(), List.of())));
    }

    /** No upper bound on the birth date (no minimum age). */
    static final LocalDate NO_UPPER_BIRTH_DATE = LocalDate.of(9999, 12, 31);
    /** No lower bound on the birth date (no maximum age). */
    static final LocalDate NO_LOWER_BIRTH_DATE = LocalDate.of(1, 1, 1);

    private static void checkAge(Integer age, String field){
        if(age != null && (age < NearbyFilter.MIN_AGE || age > NearbyFilter.MAX_AGE)){
            throw new FieldValidationException(field, "Ages from " + NearbyFilter.MIN_AGE + " to " + NearbyFilter.MAX_AGE + " only.");
        }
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

    private BoundingBox calculateBoundingBox(double latitude, double longitude, double distanceKm){

        if (!Double.isFinite(latitude) || !Double.isFinite(longitude) || !Double.isFinite(distanceKm)
                || latitude < -90 || latitude > 90|| longitude < -180 || longitude > 180 || distanceKm < 0){
            throw new IllegalArgumentException("Invalid coordinates or distance.");
        }

        double latDelta = distanceKm / 110.574;

        double minLat = Math.max(-90.0, latitude - latDelta);
        double maxLat = Math.min(90.0, latitude + latDelta);

        boolean reachesPole = minLat <= -90.0 || maxLat >= 90.0;

        if(reachesPole){
            return new BoundingBox(minLat, maxLat, -180.0, 180.0, false, true);
        }

        double maxLatitudeRadians = Math.toRadians(Math.max(Math.abs(minLat), Math.abs(maxLat)));

        double cos = Math.cos(maxLatitudeRadians);

        if(cos <= 0){
            return new BoundingBox(minLat, maxLat, -180.0, 180.0, false, true);
        }

        double lonDelta = distanceKm / (111.320 * cos);

        if(lonDelta >= 180.0){
            return new BoundingBox(minLat, maxLat, -180.0, 180.0, false, true);
        }

        double rawMinLon = longitude - lonDelta;
        double rawMaxLon = longitude + lonDelta;

        boolean crosses = rawMinLon < -180.0 || rawMaxLon > 180.0;

        double minLon = rawMinLon < -180.0 ? rawMinLon + 360.0 : rawMinLon;

        double maxLon = rawMaxLon > 180.0 ? rawMaxLon - 360.0 : rawMaxLon;

        return new BoundingBox(minLat, maxLat, minLon, maxLon, crosses, false);
    }

}