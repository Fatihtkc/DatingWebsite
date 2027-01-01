package com.datingapp.backend.web;

import com.datingapp.backend.controller.NotificationController;
import com.datingapp.backend.dto.notification.NotificationSettingsDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.NotificationService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Phase 9 (root F4): settings can be read, and PUT replaces all three switches, each of them required. */
@WebMvcTest(NotificationController.class)
@SecuredWebMvcTest
class NotificationSettingsWebTest {

    private static final String ALL_ON = "{\"matchNotificationsEnabled\":true,\"messageNotificationsEnabled\":true,\"likeNotificationsEnabled\":true}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NotificationService notificationService;

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void aMemberReadsTheirSettings() throws Exception {
        when(notificationService.getSettings(5L)).thenReturn(new NotificationSettingsDTO(true, false, true));

        mockMvc.perform(get("/api/notifications/settings"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.matchNotificationsEnabled").value(true))
            .andExpect(jsonPath("$.messageNotificationsEnabled").value(false))
            .andExpect(jsonPath("$.likeNotificationsEnabled").value(true));
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void allThreeSwitchesAreSaved() throws Exception {
        mockMvc.perform(put("/api/notifications/settings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"matchNotificationsEnabled\":true,\"messageNotificationsEnabled\":false,\"likeNotificationsEnabled\":true}"))
            .andExpect(status().isOk());

        verify(notificationService).updateSettings(eq(5L), eq(new NotificationSettingsDTO(true, false, true)));
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void aMissingSwitchIsRefusedInsteadOfBecomingFalse() throws Exception {
        mockMvc.perform(put("/api/notifications/settings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"matchNotificationsEnabled\":true}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.messageNotificationsEnabled").exists())
            .andExpect(jsonPath("$.fieldErrors.likeNotificationsEnabled").exists());

        verifyNoInteractions(notificationService);
    }

    @Test
    @WithMockAccount(id = 5, role = Role.MODERATOR)
    void staffHaveNoNotificationSettings() throws Exception {
        mockMvc.perform(get("/api/notifications/settings")).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/notifications/settings").contentType(MediaType.APPLICATION_JSON).content(ALL_ON))
            .andExpect(status().isForbidden());

        verify(notificationService, never()).updateSettings(any(), any());
    }
}
