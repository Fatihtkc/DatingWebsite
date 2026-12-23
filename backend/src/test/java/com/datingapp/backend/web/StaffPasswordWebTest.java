package com.datingapp.backend.web;

import com.datingapp.backend.controller.ManagerController;
import com.datingapp.backend.dto.PasswordChangeRequestDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.ManagerService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 5 (root issue S2): each staff password endpoint is open only to its own role, because it looks the
 * caller's id up in that role's table. Both answer 204 with no body.
 */
@WebMvcTest(ManagerController.class)
@SecuredWebMvcTest
class StaffPasswordWebTest {

    private static final String BODY = """
        {"oldPassword":"OldPassword123","newPassword":"NewPassword1234"}
        """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ManagerService managerService;

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR, email = "moderator-3@example.test")
    void aModeratorChangesTheirOwnPasswordWith204(){
        perform("/api/admin/moderator/change-password", 204);
        verify(managerService).updatePasswordModerator(eq(3L), any(PasswordChangeRequestDTO.class));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR, email = "moderator-3b@example.test")
    void aModeratorCannotUseTheManagerEndpoint(){
        // Before Phase 5 this reached the manager with id 3.
        perform("/api/admin/manager/change-password", 403);
        verifyNoInteractions(managerService);
    }

    @Test
    @WithMockAccount(id = 4, role = Role.MANAGER, email = "manager-4@example.test")
    void aManagerChangesTheirOwnPasswordWith204(){
        perform("/api/admin/manager/change-password", 204);
        verify(managerService).updatePasswordManager(eq(4L), any(PasswordChangeRequestDTO.class));
    }

    @Test
    @WithMockAccount(id = 4, role = Role.MANAGER, email = "manager-4b@example.test")
    void aManagerCannotUseTheModeratorEndpoint(){
        perform("/api/admin/moderator/change-password", 403);
        verify(managerService, never()).updatePasswordModerator(anyLong(), any());
    }

    @Test
    @WithMockAccount(id = 4, role = Role.USER, email = "member-4@example.test")
    void membersCannotUseEitherEndpoint(){
        perform("/api/admin/moderator/change-password", 403);
        perform("/api/admin/manager/change-password", 403);
        verifyNoInteractions(managerService);
    }

    @Test
    @WithMockAccount(id = 8, role = Role.MANAGER, email = "manager-8@example.test")
    void passwordChangesAreLimitedTo5Per15Minutes() throws Exception {
        for(int i = 0; i < 5; i++){
            perform("/api/admin/manager/change-password", 204);
        }
        mockMvc.perform(put("/api/admin/manager/change-password").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isTooManyRequests());
    }

    private void perform(String path, int expectedStatus){
        try{
            var result = mockMvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().is(expectedStatus));
            if(expectedStatus == 204){
                result.andExpect(content().string(""));
            } else if(expectedStatus == 403){
                result.andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            }
        } catch (Exception e){
            throw new AssertionError(e);
        }
    }
}
