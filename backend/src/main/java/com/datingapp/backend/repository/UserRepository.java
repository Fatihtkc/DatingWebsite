package com.datingapp.backend.repository;

import com.datingapp.backend.dto.stats.GenderDistributionDTO;
import com.datingapp.backend.dto.stats.RelationshipDistributionDTO;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.model.User;
import com.datingapp.backend.projection.NearbyUserProjection;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;


@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    @Query("SELECT u FROM User u WHERE u.deletedAt IS NULL AND LOWER(CONCAT(u.firstName, ' ', u.lastName)) LIKE LOWER(CONCAT('%', :name, '%'))")
    Page<User> searchByFullName(@Param("name") String name, Pageable page);

    List<User> findByBirthDateBetween(java.time.LocalDate startDate, java.time.LocalDate endDate);

    List<User> findByLocationContainingIgnoreCase(String location);
    
    List<User> findByRelationshipType(RelationshipType relationshipType);

    Optional<User> findByEmail(String email);

    /** Case-insensitive, for the cross-table e-mail uniqueness check (Phase 5). */
    Optional<User> findFirstByEmailIgnoreCase(String email);

    Optional<User> findByUsername(String username);

    Page<User> findByApprovedFalse(Pageable pageable);

    Page<User> findByApprovedTrueAndBannedFalse(Pageable pageable);

    /** The row locked until commit (Phase 8): two deletions of one account run one after the other. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    /** Staff lists (Phase 8): tombstones are not accounts any more. */
    Page<User> findByApprovedFalseAndDeletedAtIsNull(Pageable pageable);

    Page<User> findByDeletedAtIsNull(Pageable pageable);

    long countByApprovedFalseAndBannedFalseAndDeletedAtIsNull();

    // ------------------------------------------------------------------ member visibility (Phase 6a)
    // A member sees another member only if that member is approved, not banned, and there is no block in either
    // direction. Staff endpoints do not use these. Keep the queries in step with each other and with the
    // like and match list queries.

    @Query("""
        SELECT u FROM User u
        WHERE u.id = :id AND u.approved = TRUE AND u.banned = FALSE AND u.deletedAt IS NULL
        AND NOT EXISTS (SELECT b FROM UserBlock b
                        WHERE (b.blocker.id = :viewerId AND b.blocked.id = u.id)
                           OR (b.blocker.id = u.id AND b.blocked.id = :viewerId))
        """)
    Optional<User> findVisibleToMember(@Param("id") Long id, @Param("viewerId") Long viewerId);

    @Query(value = """
        SELECT u FROM User u
        WHERE u.id <> :viewerId AND u.approved = TRUE AND u.banned = FALSE AND u.deletedAt IS NULL
        AND NOT EXISTS (SELECT b FROM UserBlock b
                        WHERE (b.blocker.id = :viewerId AND b.blocked.id = u.id)
                           OR (b.blocker.id = u.id AND b.blocked.id = :viewerId))
        """,
        countQuery = """
        SELECT COUNT(u) FROM User u
        WHERE u.id <> :viewerId AND u.approved = TRUE AND u.banned = FALSE AND u.deletedAt IS NULL
        AND NOT EXISTS (SELECT b FROM UserBlock b
                        WHERE (b.blocker.id = :viewerId AND b.blocked.id = u.id)
                           OR (b.blocker.id = u.id AND b.blocked.id = :viewerId))
        """)
    Page<User> findAllVisibleToMember(@Param("viewerId") Long viewerId, Pageable pageable);

    /** Members, not counting deleted accounts (tombstones). */
    @Query("SELECT COUNT(u) FROM User u WHERE u.deletedAt IS NULL")
    Long countAllUsers();

    @Query("SELECT new com.datingapp.backend.dto.stats.GenderDistributionDTO( u.gender, COUNT(u) ) FROM User u WHERE u.deletedAt IS NULL GROUP BY u.gender")
    List<GenderDistributionDTO> genderDistribution();

    /**
     * F12: the mean of completed years on the given day (TIMESTAMPDIFF counts whole years, so someone whose
     * birthday is later this year is not a year older yet; the old YEAR() difference was). Deleted accounts left out.
     */
    @Query(value = "SELECT AVG(TIMESTAMPDIFF(YEAR, birth_date, :today)) FROM users WHERE birth_date IS NOT NULL AND deleted_at IS NULL",
        nativeQuery = true)
    Double averageAgeOn(@Param("today") java.time.LocalDate today);

    @Query("SELECT new com.datingapp.backend.dto.stats.RelationshipDistributionDTO( u.relationshipType, COUNT(u) ) FROM User u WHERE u.deletedAt IS NULL GROUP BY u.relationshipType")
    List<RelationshipDistributionDTO> relationshipTypes();

    @Query(
        value = """
            SELECT
                u.id AS id,
                u.username AS username,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.birth_date AS birthDate,
                u.gender AS gender,
                u.body_type AS bodyType,
                u.relationship_type AS relationshipType,
                u.smoke AS smoke,
                u.alcohol AS alcohol,
                u.diet AS diet,
                u.shorter_bio AS shorterBio,
                u.height AS height,
                u.location AS location,
                u.hobbies AS hobbies,
                u.favorite_music AS favoriteMusic,
                u.weekend_plans AS weekendPlans,

                -- Whole kilometres, rounded up, at least 1: nothing finer than 1 km leaves the database.
                CAST(GREATEST(1, CEIL(
                    ST_Distance_Sphere(
                        u.location_point,
                        ST_SRID(
                            POINT(:longitude, :latitude),
                            4326
                        )
                    ) / 1000.0
                )) AS SIGNED) AS distance

            FROM users u

            WHERE u.approved = TRUE
            AND u.banned = FALSE
            AND u.deleted_at IS NULL
            AND u.location_point IS NOT NULL
            AND u.id <> :requesterId

            AND (
                :allLongitudes = TRUE
                OR (
                    :crossesAntimeridian = FALSE
                    AND MBRContains(
                        ST_GeomFromText(
                            CONCAT(
                                'POLYGON((',
                                :minLongitude, ' ', :minLatitude, ',',
                                :maxLongitude, ' ', :minLatitude, ',',
                                :maxLongitude, ' ', :maxLatitude, ',',
                                :minLongitude, ' ', :maxLatitude, ',',
                                :minLongitude, ' ', :minLatitude,
                                '))'
                            ),
                            4326,
                            'axis-order=long-lat'
                        ),
                        u.location_point
                    )
                )
                OR (
                    :crossesAntimeridian = TRUE
                    AND (
                        MBRContains(
                            ST_GeomFromText(
                                CONCAT(
                                    'POLYGON((',
                                    :minLongitude, ' ', :minLatitude, ',',
                                    '180 ', :minLatitude, ',',
                                    '180 ', :maxLatitude, ',',
                                    :minLongitude, ' ', :maxLatitude, ',',
                                    :minLongitude, ' ', :minLatitude,
                                    '))'
                                ),
                                4326,
                                'axis-order=long-lat'
                            ),
                            u.location_point
                        )
                        OR
                        MBRContains(
                            ST_GeomFromText(
                                CONCAT(
                                    'POLYGON((',
                                    '-180 ', :minLatitude, ',',
                                    :maxLongitude, ' ', :minLatitude, ',',
                                    :maxLongitude, ' ', :maxLatitude, ',',
                                    '-180 ', :maxLatitude, ',',
                                    '-180 ', :minLatitude,
                                    '))'
                                ),
                                4326,
                                'axis-order=long-lat'
                            ),
                            u.location_point
                        )
                    )
                )
            )

            AND NOT EXISTS (
                SELECT 1
                FROM user_blocks ub
                WHERE
                    (ub.blocker_id = :requesterId
                    AND ub.blocked_id = u.id)
                    OR
                    (ub.blocker_id = u.id
                    AND ub.blocked_id = :requesterId)
            )

            -- F10: nobody the caller already liked (an unmatch or block deletes the likes, so they may come back),
            -- and the optional filters. '' means "any"; the birth-date bounds come from the age range and the
            -- application clock (UserServiceImpl), sentinel dates when there is no bound.
            AND NOT EXISTS (
                SELECT 1 FROM user_likes ul
                WHERE ul.liker_id = :requesterId AND ul.liked_id = u.id
            )
            AND (:gender = '' OR u.gender = :gender)
            AND (:relationshipType = '' OR u.relationship_type = :relationshipType)
            AND u.birth_date <= :bornOnOrBefore
            AND u.birth_date > :bornAfter

            AND ST_Distance_Sphere(
                u.location_point,
                ST_SRID(
                    POINT(:longitude, :latitude),
                    4326
                )
            ) / 1000.0 <= :distance

            -- Ordered by the rounded distance, then id, so the order reveals nothing finer than 1 km either.
            ORDER BY distance ASC, u.id ASC
            """,

        countQuery = """
            SELECT COUNT(*)
            FROM users u

            WHERE u.approved = TRUE
            AND u.banned = FALSE
            AND u.deleted_at IS NULL
            AND u.location_point IS NOT NULL
            AND u.id <> :requesterId

            AND (
                :allLongitudes = TRUE
                OR (
                    :crossesAntimeridian = FALSE
                    AND MBRContains(
                        ST_GeomFromText(
                            CONCAT(
                                'POLYGON((',
                                :minLongitude, ' ', :minLatitude, ',',
                                :maxLongitude, ' ', :minLatitude, ',',
                                :maxLongitude, ' ', :maxLatitude, ',',
                                :minLongitude, ' ', :maxLatitude, ',',
                                :minLongitude, ' ', :minLatitude,
                                '))'
                            ),
                            4326,
                            'axis-order=long-lat'
                        ),
                        u.location_point
                    )
                )
                OR (
                    :crossesAntimeridian = TRUE
                    AND (
                        MBRContains(
                            ST_GeomFromText(
                                CONCAT(
                                    'POLYGON((',
                                    :minLongitude, ' ', :minLatitude, ',',
                                    '180 ', :minLatitude, ',',
                                    '180 ', :maxLatitude, ',',
                                    :minLongitude, ' ', :maxLatitude, ',',
                                    :minLongitude, ' ', :minLatitude,
                                    '))'
                                ),
                                4326,
                                'axis-order=long-lat'
                            ),
                            u.location_point
                        )
                        OR
                        MBRContains(
                            ST_GeomFromText(
                                CONCAT(
                                    'POLYGON((',
                                    '-180 ', :minLatitude, ',',
                                    :maxLongitude, ' ', :minLatitude, ',',
                                    :maxLongitude, ' ', :maxLatitude, ',',
                                    '-180 ', :maxLatitude, ',',
                                    '-180 ', :minLatitude,
                                    '))'
                                ),
                                4326,
                                'axis-order=long-lat'
                            ),
                            u.location_point
                        )
                    )
                )
            )

            AND NOT EXISTS (
                SELECT 1
                FROM user_blocks ub
                WHERE
                    (ub.blocker_id = :requesterId
                    AND ub.blocked_id = u.id)
                    OR
                    (ub.blocker_id = u.id
                    AND ub.blocked_id = :requesterId)
            )

            -- F10: nobody the caller already liked (an unmatch or block deletes the likes, so they may come back),
            -- and the optional filters. '' means "any"; the birth-date bounds come from the age range and the
            -- application clock (UserServiceImpl), sentinel dates when there is no bound.
            AND NOT EXISTS (
                SELECT 1 FROM user_likes ul
                WHERE ul.liker_id = :requesterId AND ul.liked_id = u.id
            )
            AND (:gender = '' OR u.gender = :gender)
            AND (:relationshipType = '' OR u.relationship_type = :relationshipType)
            AND u.birth_date <= :bornOnOrBefore
            AND u.birth_date > :bornAfter

            AND ST_Distance_Sphere(
                u.location_point,
                ST_SRID(
                    POINT(:longitude, :latitude),
                    4326
                )
            ) / 1000.0 <= :distance
            """,

        nativeQuery = true
    )
    Page<NearbyUserProjection> findUsersWithinDistance(
        @Param("requesterId") Long requesterId,
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        // Whole km. With an integer radius, "exact distance <= radius" (the WHERE clause) is the same test as
        // "rounded-up distance <= radius", so membership agrees with the distance shown.
        @Param("distance") int distance,
        @Param("minLatitude") double minLatitude,
        @Param("maxLatitude") double maxLatitude,
        @Param("minLongitude") double minLongitude,
        @Param("maxLongitude") double maxLongitude,
        @Param("crossesAntimeridian") boolean crossesAntimeridian,
        @Param("allLongitudes") boolean allLongitudes,
        // F10 filters: '' for any gender or relationship type; birth-date bounds (sentinels when unbounded).
        @Param("gender") String gender,
        @Param("relationshipType") String relationshipType,
        @Param("bornOnOrBefore") java.time.LocalDate bornOnOrBefore,
        @Param("bornAfter") java.time.LocalDate bornAfter,
        Pageable pageable
    );

    /** PasswordMigrationConfig (F12): only rows that do not look like a BCrypt hash. */
    java.util.List<com.datingapp.backend.model.User> findByPasswordNotLike(String pattern);
}
