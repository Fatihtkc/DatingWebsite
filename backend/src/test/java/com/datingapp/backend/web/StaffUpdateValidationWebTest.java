package com.datingapp.backend.web;

import com.datingapp.backend.controller.ManagerController;
import com.datingapp.backend.dto.moderator.ModeratorUpdateDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.ManagerService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 9 (root F9): a staff update is a full update with required name, e-mail and phone (a partial body used
 * to wipe fields, and a missing e-mail or phone broke on the NOT NULL column); hiring needs a phone too.
 */
@WebMvcTest(ManagerController.class)
@SecuredWebMvcTest
class StaffUpdateValidationWebTest {

    private static final String FULL =
        "{\"firstName\":\"Ada\",\"lastName\":\"Staff\",\"email\":\"ada@example.test\",\"phone\":\"+905551112233\",\"birthDate\":\"1990-01-02\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ManagerService managerService;

    @MockitoBean
    private com.datingapp.backend.service.StaffActionLog staffActions;

    @Test
    @WithMockAccount(id = 1, role = Role.MANAGER, email = "manager-upd-1@example.test")
    void aFullUpdateReachesTheServiceForThePathId() throws Exception {
        update("/api/admin/moderators/7", FULL.replace("{", "{\"id\":99,")).andExpect(status().isOk());

        verify(managerService).updateModerator(eq(7L), argThat((ModeratorUpdateDTO dto) -> "Ada".equals(dto.getFirstName())), isNull());
    }

    @Test
    @WithMockAccount(id = 1, role = Role.MANAGER, email = "manager-upd-2@example.test")
    void aPartialModeratorUpdateIsRefused() throws Exception {
        update("/api/admin/moderators/7", "{\"firstName\":\"Ada\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.lastName").exists())
            .andExpect(jsonPath("$.fieldErrors.email").exists())
            .andExpect(jsonPath("$.fieldErrors.phone").exists());

        verifyNoInteractions(managerService);
    }

    @Test
    @WithMockAccount(id = 1, role = Role.MANAGER, email = "manager-upd-3@example.test")
    void aManagerUpdateWithABlankPhoneIsRefused() throws Exception {
        update("/api/admin/managers/2", FULL.replace("+905551112233", ""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.phone").exists());

        verifyNoInteractions(managerService);
    }

    @Test
    @WithMockAccount(id = 1, role = Role.MANAGER, email = "manager-upd-4@example.test")
    void hiringWithoutAPhoneIsRefused() throws Exception {
        String body = "{\"firstName\":\"Ada\",\"lastName\":\"Staff\",\"email\":\"ada2@example.test\",\"password\":\"Password12345\"}";

        mockMvc.perform(multipart("/api/admin/moderators").file(json(body)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.phone").exists());
        mockMvc.perform(multipart("/api/admin/managers").file(json(body)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.phone").exists());

        verifyNoInteractions(managerService);
    }

    private ResultActions update(String path, String body) throws Exception {
        return mockMvc.perform(multipart(HttpMethod.PUT, path).file(json(body)));
    }

    private static MockMultipartFile json(String body){
        return new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE, body.getBytes(StandardCharsets.UTF_8));
    }
}
