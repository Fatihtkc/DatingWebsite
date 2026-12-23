package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.user.UserUpdateDTO;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Phase 3: the nearby centre is the stored location, stored locations are rounded, profile updates cannot move it. */
@ExtendWith(MockitoExtension.class)
class UserServiceLocationTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private UserServiceImpl userService;

    @Test
    void nearbySearchesFromTheStoredLocationUnsortedAndWithTheWholeKmRadius(){
        when(userRepository.findById(3L)).thenReturn(Optional.of(userAt(41.008, 28.978)));
        when(userRepository.findUsersWithinDistance(anyLong(), anyDouble(), anyDouble(), anyInt(), anyDouble(),
                anyDouble(), anyDouble(), anyDouble(), anyBoolean(), anyBoolean(), anyString(), anyString(), any(), any(), any()))
            .thenReturn(Page.empty());

        userService.getNearbyUsers(3L, 25, PageRequest.of(2, 10, Sort.by("location_point")));

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(userRepository).findUsersWithinDistance(eq(3L), eq(41.008), eq(28.978), eq(25), anyDouble(),
            anyDouble(), anyDouble(), anyDouble(), anyBoolean(), anyBoolean(), eq(""), eq(""), any(), any(), page.capture());
        assertThat(page.getValue().getPageNumber()).isEqualTo(2);
        assertThat(page.getValue().getPageSize()).isEqualTo(10);
        assertThat(page.getValue().getSort().isUnsorted()).as("client sort must be dropped").isTrue();
    }

    @Test
    void nearbyRejectsARadiusOutside1To100(){
        assertThatThrownBy(() -> userService.getNearbyUsers(3L, 0, PageRequest.of(0, 20)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> userService.getNearbyUsers(3L, 101, PageRequest.of(0, 20)))
            .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(userRepository);
    }

    @Test
    void nearbyForAnUnknownCallerIsNotFound(){
        when(userRepository.findById(3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getNearbyUsers(3L, 10, PageRequest.of(0, 20)))
            .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void updateLocationStoresThreeDecimalsInLongitudeLatitudeOrder(){
        User user = userAt(0, 0);
        when(userRepository.findById(3L)).thenReturn(Optional.of(user));

        userService.updateLocation(3L, 41.008249, -28.978451);

        Point stored = user.getLocationPoint();
        assertThat(stored.getSRID()).isEqualTo(4326);
        assertThat(stored.getY()).isEqualTo(41.008);
        assertThat(stored.getX()).isEqualTo(-28.978);
        verify(userRepository).save(user);
    }

    @Test
    void updateLocationRejectsImpossibleCoordinates(){
        when(userRepository.findById(3L)).thenReturn(Optional.of(userAt(0, 0)));

        assertThatThrownBy(() -> userService.updateLocation(3L, Double.NaN, 29))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> userService.updateLocation(3L, 41, 180.5))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void roundingIsHalfUpToThreeDecimals(){
        assertThat(UserServiceImpl.roundCoordinate(41.0085)).isEqualTo(41.009);
        assertThat(UserServiceImpl.roundCoordinate(41.0084999)).isEqualTo(41.008);
        assertThat(UserServiceImpl.roundCoordinate(-28.9785)).isEqualTo(-28.979);
        assertThat(UserServiceImpl.roundCoordinate(180.0)).isEqualTo(180.0);
    }

    @Test
    void aProfileUpdateNeverMovesTheStoredLocation(){
        User user = userAt(41.008, 28.978);
        Point before = user.getLocationPoint();
        when(userRepository.findById(3L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        UserUpdateDTO dto = new UserUpdateDTO();
        dto.setFirstName("Ada");
        userService.updateUser(3L, dto);

        assertThat(user.getLocationPoint()).isSameAs(before);
    }

    private static User userAt(double latitude, double longitude){
        User user = new User();
        user.setId(3L);
        user.setEmail("member@example.test");
        user.setLocationPoint(new GeometryFactory(new PrecisionModel(), 4326)
            .createPoint(new Coordinate(longitude, latitude)));
        return user;
    }
}
