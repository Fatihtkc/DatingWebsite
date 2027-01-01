package com.datingapp.backend.repository;

import com.datingapp.backend.model.User;
import com.datingapp.backend.support.MySqlIntegrationTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The location column (POINT SRID 4326) must survive a round trip through Hibernate Spatial with the
 * axis order the native `nearby` query assumes: x = longitude, y = latitude. Verified against MySQL's
 * own geographic functions, which no in-memory database can emulate. Rolled back after the test.
 */
@MySqlIntegrationTest
@Transactional
class UserLocationPersistenceIT {

    private static final double ISTANBUL_LONGITUDE = 28.9784;
    private static final double ISTANBUL_LATITUDE = 41.0082;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void storesTheLocationWithSrid4326AndLongitudeLatitudeOrder(){
        User user = new User();
        user.setUsername("location_it");
        user.setEmail("location-it@example.test");
        user.setBirthDate(java.time.LocalDate.of(1990, 1, 1));
        user.setPassword("not-a-real-hash");
        // Same construction as UserServiceImpl.createLocationPoint(longitude, latitude).
        user.setLocationPoint(new GeometryFactory(new PrecisionModel(), 4326)
            .createPoint(new Coordinate(ISTANBUL_LONGITUDE, ISTANBUL_LATITUDE)));

        Long id = userRepository.saveAndFlush(user).getId();
        entityManager.clear();

        Object[] stored = (Object[]) entityManager.createNativeQuery(
                "SELECT ST_SRID(location_point), ST_Longitude(location_point), ST_Latitude(location_point) FROM users WHERE id = :id")
            .setParameter("id", id)
            .getSingleResult();

        assertThat(((Number) stored[0]).intValue()).isEqualTo(4326);
        assertThat(((Number) stored[1]).doubleValue()).isCloseTo(ISTANBUL_LONGITUDE, within(1e-9));
        assertThat(((Number) stored[2]).doubleValue()).isCloseTo(ISTANBUL_LATITUDE, within(1e-9));

        Point reloaded = userRepository.findById(id).orElseThrow().getLocationPoint();
        assertThat(reloaded.getX()).isCloseTo(ISTANBUL_LONGITUDE, within(1e-9));
        assertThat(reloaded.getY()).isCloseTo(ISTANBUL_LATITUDE, within(1e-9));
    }
}
