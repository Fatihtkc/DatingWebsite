package com.datingapp.backend.web;

import com.datingapp.backend.controller.DiscoverController;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.DiscoverService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.records.NearbyFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Discover: only a whole-km radius around the caller's stored location (never coordinates), filters, and passes. */
@WebMvcTest(DiscoverController.class)
@SecuredWebMvcTest
class DiscoverWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DiscoverService discoverService;

        @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void searchesFromTheCallerAndIgnoresClientCoordinates() throws Exception {
        when(discoverService.recommend(eq(3L), eq(25), any(NearbyFilter.class), eq(20))).thenReturn(List.of());

        mockMvc.perform(get("/api/discover")
                .param("distanceKm", "25")
                .param("lat", "48.8566").param("lon", "2.3522"))
            .andExpect(status().isOk());

        // Only the caller's id, the radius and the (here empty) filters reach the service: there is no way to pass a centre.
        verify(discoverService).recommend(eq(3L), eq(25), eq(NearbyFilter.NONE), eq(20));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void defaultsTo50KmAnd20People() throws Exception {
        when(discoverService.recommend(eq(3L), eq(50), any(NearbyFilter.class), eq(20))).thenReturn(List.of());

        mockMvc.perform(get("/api/discover")).andExpect(status().isOk());

        verify(discoverService).recommend(eq(3L), eq(50), eq(NearbyFilter.NONE), eq(20));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void passesTheDiscoverFiltersToTheService() throws Exception {
        when(discoverService.recommend(eq(3L), eq(30), any(NearbyFilter.class), eq(20))).thenReturn(List.of());

        mockMvc.perform(get("/api/discover").param("distanceKm", "30").param("minAge", "25").param("maxAge", "35")
                .param("gender", "FEMALE").param("relationshipType", "FRIENDSHIP"))
            .andExpect(status().isOk());

        verify(discoverService).recommend(eq(3L), eq(30),
            eq(new NearbyFilter(25, 35, Gender.FEMALE, RelationshipType.FRIENDSHIP)), eq(20));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void refusesAgesOutside18To120AndUnknownValues() throws Exception {
        for(String[] bad : new String[][]{{"minAge", "17"}, {"maxAge", "121"}}){
            mockMvc.perform(get("/api/discover").param(bad[0], bad[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors." + bad[0]).exists());
        }
        for(String[] bad : new String[][]{{"gender", "ROBOT"}, {"relationshipType", "x"}, {"minAge", "2.5"}}){
            mockMvc.perform(get("/api/discover").param(bad[0], bad[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }

        verifyNoInteractions(discoverService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void rejectsAFractionalRadius() throws Exception {
        mockMvc.perform(get("/api/discover").param("distanceKm", "2.5"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(discoverService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void rejectsARadiusOutside1To100() throws Exception {
        for(String radius : new String[]{"0", "101"}){
            // Was a 500 until Phase 4 fixed the mapping of method-parameter validation (root issue F1).
            mockMvc.perform(get("/api/discover").param("distanceKm", radius))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.distanceKm").exists());
        }

        verify(discoverService, never()).recommend(anyLong(), anyInt(), any(NearbyFilter.class), anyInt());
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void limitsHowManyPeopleCanBeAskedFor() throws Exception {
        for(String limit : new String[]{"0", "51"}){
            mockMvc.perform(get("/api/discover").param("limit", limit))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.limit").exists());
        }
        verifyNoInteractions(discoverService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void passesAndTakesAPassBackAsTheCaller() throws Exception {
        mockMvc.perform(post("/api/discover/8/pass")).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/discover/8/pass")).andExpect(status().isNoContent());

        verify(discoverService).pass(3L, 8L);
        verify(discoverService).undoPass(3L, 8L);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR)
    void isForMembersOnly() throws Exception {
        mockMvc.perform(get("/api/discover")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/discover/8/pass")).andExpect(status().isForbidden());

        verifyNoInteractions(discoverService);
    }
}
