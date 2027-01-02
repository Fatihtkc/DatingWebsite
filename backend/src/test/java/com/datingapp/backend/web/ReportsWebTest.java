package com.datingapp.backend.web;

import com.datingapp.backend.controller.UserStatsController;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.UserStatsService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** V20: the reports are for managers and cover 7 to 365 days. */
@WebMvcTest(UserStatsController.class)
@SecuredWebMvcTest
class ReportsWebTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private UserStatsService service;

    @Test
    @WithMockAccount(role = Role.MANAGER)
    void aManagerChoosesThePeriod() throws Exception {
        mockMvc.perform(get("/api/stats/activity?days=90")).andExpect(status().isOk());
        mockMvc.perform(get("/api/stats/team")).andExpect(status().isOk());
        verify(service).activity(90);
        verify(service).team(30);

        for (String days : new String[]{"6", "366"}){
            mockMvc.perform(get("/api/stats/activity").param("days", days)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED")).andExpect(jsonPath("$.fieldErrors.days").exists());
        }
    }

    @Test
    @WithMockAccount(role = Role.MODERATOR)
    void aModeratorMayNotReadThem() throws Exception {
        mockMvc.perform(get("/api/stats/activity")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/stats/team")).andExpect(status().isForbidden());
    }
}
