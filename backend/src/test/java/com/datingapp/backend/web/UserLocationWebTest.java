package com.datingapp.backend.web;

import com.datingapp.backend.controller.UserController;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.records.NearbyFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 3 (location privacy) contract of UserController: the nearby search takes only a whole-km radius
 * and searches from the caller's stored location, and the location changes only through
 * PUT /api/users/me/location (USER only, validated, 10 per hour per user).
 */
@WebMvcTest(UserController.class)
@SecuredWebMvcTest
class UserLocationWebTest {

    private static final String ISTANBUL = """
        {"latitude":41.0082,"longitude":28.9784}
        """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    // ------------------------------------------------------------------ GET /api/users/nearby

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void nearbySearchesFromTheCallerAndIgnoresClientCoordinates() throws Exception {
        when(userService.getNearbyUsers(eq(3L), eq(25), any(NearbyFilter.class), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/users/nearby")
                .param("distanceKm", "25")
                .param("lat", "48.8566").param("lon", "2.3522"))
            .andExpect(status().isOk());

        // Only the caller's id, the radius and the (here empty) filters reach the service: there is no way to pass a centre.
        verify(userService).getNearbyUsers(eq(3L), eq(25), eq(NearbyFilter.NONE), any(Pageable.class));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void nearbyDefaultsTo50Km() throws Exception {
        when(userService.getNearbyUsers(eq(3L), eq(50), any(NearbyFilter.class), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/users/nearby")).andExpect(status().isOk());

        verify(userService).getNearbyUsers(eq(3L), eq(50), eq(NearbyFilter.NONE), any(Pageable.class));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void nearbyPassesTheDiscoverFiltersToTheService() throws Exception {
        when(userService.getNearbyUsers(eq(3L), eq(30), any(NearbyFilter.class), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/users/nearby").param("distanceKm", "30").param("minAge", "25").param("maxAge", "35")
                .param("gender", "FEMALE").param("relationshipType", "FRIENDSHIP"))
            .andExpect(status().isOk());

        verify(userService).getNearbyUsers(eq(3L), eq(30),
            eq(new NearbyFilter(25, 35, Gender.FEMALE, RelationshipType.FRIENDSHIP)), any(Pageable.class));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void nearbyRefusesAgesOutside18To120AndUnknownValues() throws Exception {
        for(String[] bad : new String[][]{{"minAge", "17"}, {"maxAge", "121"}}){
            mockMvc.perform(get("/api/users/nearby").param(bad[0], bad[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors." + bad[0]).exists());
        }
        for(String[] bad : new String[][]{{"gender", "ROBOT"}, {"relationshipType", "x"}, {"minAge", "2.5"}}){
            mockMvc.perform(get("/api/users/nearby").param(bad[0], bad[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void nearbyRejectsAFractionalRadius() throws Exception {
        mockMvc.perform(get("/api/users/nearby").param("distanceKm", "2.5"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void nearbyRejectsARadiusOutside1To100() throws Exception {
        for(String radius : new String[]{"0", "101"}){
            // Was a 500 until Phase 4 fixed the mapping of method-parameter validation (root issue F1).
            mockMvc.perform(get("/api/users/nearby").param("distanceKm", radius))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.distanceKm").exists());
        }

        verify(userService, never()).getNearbyUsers(anyLong(), anyInt(), any(NearbyFilter.class), any());
    }

    // ------------------------------------------------------------------ PUT /api/users/me/location

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void userCanUpdateTheirOwnLocation() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isNoContent());

        verify(userService).updateLocation(3L, 41.0082, 28.9784);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR)
    void staffWithTheSameNumericIdCannotMoveAMember() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        verifyNoInteractions(userService);
    }

    @Test
    void anonymousCannotUpdateALocation() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isUnauthorized());

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void locationOutOfRangeOrMissingIsAValidationError() throws Exception {
        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":91,\"longitude\":29}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.latitude").exists());

        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":41}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.longitude").exists());

        verify(userService, never()).updateLocation(anyLong(), anyDouble(), anyDouble());
    }

    @Test
    @WithMockAccount(id = 77, role = Role.USER, email = "rate-limited@example.test")
    void locationUpdatesAreLimitedTo10PerHourPerUser() throws Exception {
        // USER buckets are keyed by the account e-mail (RateLimitFilter uses auth.getName()), so this test
        // has its own e-mail and no other test in this cached context shares the bucket.
        for(int i = 0; i < 10; i++){
            mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
                .andExpect(status().isNoContent());
        }

        mockMvc.perform(put("/api/users/me/location").contentType(MediaType.APPLICATION_JSON).content(ISTANBUL))
            .andExpect(status().isTooManyRequests());

        verify(userService, times(10)).updateLocation(77L, 41.0082, 28.9784);
    }
}
