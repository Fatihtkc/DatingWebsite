package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.projection.NearbyUserProjection;
import com.datingapp.backend.recommendation.Candidate;
import com.datingapp.backend.recommendation.MatchScorer;
import com.datingapp.backend.recommendation.Traits;
import com.datingapp.backend.records.BoundingBox;
import com.datingapp.backend.records.NearbyFilter;
import com.datingapp.backend.repository.RecommendationSignals;
import com.datingapp.backend.repository.UserLikeRepository;
import com.datingapp.backend.repository.UserPassRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.DiscoverService;
import com.datingapp.backend.service.MemberVisibilityService;
import com.datingapp.backend.service.UserImageService;

import lombok.RequiredArgsConstructor;

import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DiscoverServiceImpl implements DiscoverService {

    static final int MIN_DISTANCE_KM = 1;
    static final int MAX_DISTANCE_KM = 100;
    /** How long a pass hides someone. */
    static final int PASS_DAYS = 30;
    /** The nearest people who are scored; further ones get their turn once these are liked or passed on. */
    static final int MAX_CANDIDATES = 300;

    /** No bound on the birth date (no minimum or maximum age). */
    private static final LocalDate NO_UPPER_BIRTH_DATE = LocalDate.of(9999, 12, 31);
    private static final LocalDate NO_LOWER_BIRTH_DATE = LocalDate.of(1, 1, 1);

    private final UserRepository userRepository;
    private final UserLikeRepository likeRepository;
    private final UserPassRepository passRepository;
    private final RecommendationSignals signals;
    private final UserImageService userImageService;
    private final MemberVisibilityService memberVisibilityService;
    private final UserMapper userMapper;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<NearbyUserDTO> recommend(Long memberId, int distanceKm, NearbyFilter filter, int limit){

        User member = userRepository.findById(memberId)
            .orElseThrow(() -> new UserNotFoundException("User not found with id: " + memberId));
        LocalDateTime now = LocalDateTime.now(clock);

        Map<Long, NearbyUserProjection> people = findCandidates(member, distanceKm, filter, now).stream()
            .collect(Collectors.toMap(NearbyUserProjection::getId, Function.identity()));
        if (people.isEmpty()){
            return List.of();
        }

        List<Long> best = rank(member, List.copyOf(people.values()), now).stream().limit(limit).toList();
        Map<Long, List<UserImage>> images = userImageService.loadApprovedImagesByUserIds(best);

        return best.stream().map(id -> userMapper.toNearbyDTO(people.get(id), images.getOrDefault(id, List.of()))).toList();
    }

    private List<Long> rank(User member, List<NearbyUserProjection> people, LocalDateTime now){
        LocalDate today = now.toLocalDate();
        Traits traits = Traits.of(member, today);
        List<Traits> liked = signals.recentlyLiked(member.getId(), today);
        List<Traits> passed = signals.recentlyPassed(member.getId(), today);

        Map<Long, Double> scores = new HashMap<>();
        for (Candidate candidate : signals.candidates(member, people, today)){
            scores.put(candidate.id(), MatchScorer.score(member.getId(), traits, liked, passed, candidate, now));
        }
        return scores.entrySet().stream()
            .sorted(Map.Entry.<Long, Double>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
            .map(Map.Entry::getKey).toList();
    }

    private List<NearbyUserProjection> findCandidates(User member, int distanceKm, NearbyFilter filter, LocalDateTime now){

        if (distanceKm < MIN_DISTANCE_KM || distanceKm > MAX_DISTANCE_KM){
            throw new IllegalArgumentException("Invalid distance.");
        }
        checkAge(filter.minAge(), "minAge");
        checkAge(filter.maxAge(), "maxAge");
        if (filter.minAge() != null && filter.maxAge() != null && filter.minAge() > filter.maxAge()){
            throw new FieldValidationException("minAge", "The minimum age cannot be above the maximum age.");
        }

        // The centre is always the caller's own stored location, never a client-supplied point, so nobody
        // can measure distances from arbitrary places (triangulation).
        Point centre = member.getLocationPoint();
        BoundingBox bounds = calculateBoundingBox(centre.getY(), centre.getX(), distanceKm);

        // Completed years: age A means born in (today - (A + 1) years, today - A years].
        LocalDate today = now.toLocalDate();
        LocalDate bornOnOrBefore = filter.minAge() != null ? today.minusYears(filter.minAge()) : NO_UPPER_BIRTH_DATE;
        LocalDate bornAfter = filter.maxAge() != null ? today.minusYears(filter.maxAge() + 1L) : NO_LOWER_BIRTH_DATE;

        return userRepository.findUsersWithinDistance(
            member.getId(), centre.getY(), centre.getX(), distanceKm, bounds.minLatitude(), bounds.maxLatitude(),
            bounds.minLongitude(), bounds.maxLongitude(), bounds.crossesAntimeridian(), bounds.allLongitudes(),
            filter.gender() != null ? filter.gender().name() : "",
            filter.relationshipType() != null ? filter.relationshipType().name() : "",
            bornOnOrBefore, bornAfter, now.minusDays(PASS_DAYS), MAX_CANDIDATES);
    }

    private static void checkAge(Integer age, String field){
        if (age != null && (age < NearbyFilter.MIN_AGE || age > NearbyFilter.MAX_AGE)){
            throw new FieldValidationException(field, "Ages from " + NearbyFilter.MIN_AGE + " to " + NearbyFilter.MAX_AGE + " only.");
        }
    }

    @Override
    @Transactional
    public void pass(Long memberId, Long passedId){
        if (memberId.equals(passedId)){
            throw new IllegalArgumentException("A member cannot pass on themselves.");
        }
        memberVisibilityService.requireVisible(passedId, memberId);

        if (likeRepository.findByLikerIdAndLikedId(memberId, passedId).isEmpty()){
            passRepository.record(memberId, passedId, LocalDateTime.now(clock));
        }
    }

    @Override
    @Transactional
    public void undoPass(Long memberId, Long passedId){
        passRepository.delete(memberId, passedId);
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
