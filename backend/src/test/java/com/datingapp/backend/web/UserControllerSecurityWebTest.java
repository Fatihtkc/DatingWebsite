package com.datingapp.backend.web;

import com.datingapp.backend.controller.UserController;
import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.user.UserProfileDTO;
import com.datingapp.backend.exception.InvalidPasswordException;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.dto.user.UserUpdateDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pins the current authorization rules of UserController before the security phases change them.
 */
@WebMvcTest(UserController.class)
@SecuredWebMvcTest
class UserControllerSecurityWebTest {

    private static final String VALID_UPDATE = """
        {"firstName":"Ada","lastName":"Lovelace","gender":"FEMALE"}
        """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    void anonymousRequestsGetTheJson401Envelope() throws Exception {
        mockMvc.perform(get("/api/users/profile"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void userCanReadOwnProfile() throws Exception {
        UserProfileDTO profile = new UserProfileDTO();
        profile.setId(3L);
        when(userService.getUserById(3L)).thenReturn(profile);

        mockMvc.perform(get("/api/users/profile"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(3));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR)
    void staffCannotUseMemberOnlyEndpoints() throws Exception {
        mockMvc.perform(get("/api/users/profile"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/users/nearby"))
            .andExpect(status().isForbidden());

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "member-3@example.test")
    void aMemberChangesTheirOwnPasswordAndGetsANewTokenPair() throws Exception {
        when(userService.changeOwnPassword(3L, "OldPassword123", "NewPassword1234"))
            .thenReturn(new JwtResponseDTO(3L, "member", "new-access", "new-refresh", Role.USER));

        mockMvc.perform(put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"oldPassword\":\"OldPassword123\",\"newPassword\":\"NewPassword1234\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").value("new-access"))
            .andExpect(jsonPath("$.refreshToken").doesNotExist())
            .andExpect(cookie().value("soulm_refresh", "new-refresh"));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "member-3b@example.test")
    void aWeakNewPasswordIsAValidationErrorAndAWrongCurrentOneIs400InvalidPassword() throws Exception {
        mockMvc.perform(put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"oldPassword\":\"OldPassword123\",\"newPassword\":\"short\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.newPassword").exists());

        when(userService.changeOwnPassword(eq(3L), eq("WrongPassword1"), anyString()))
            .thenThrow(new InvalidPasswordException("The current password is incorrect."));

        mockMvc.perform(put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"oldPassword\":\"WrongPassword1\",\"newPassword\":\"NewPassword1234\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR, email = "moderator-3c@example.test")
    void staffCannotUseTheMemberPasswordEndpoint() throws Exception {
        mockMvc.perform(put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"oldPassword\":\"OldPassword123\",\"newPassword\":\"NewPassword1234\"}"))
            .andExpect(status().isForbidden());

        verifyNoInteractions(userService);
    }

    // ------------------------------------------------------------------ Phase 6a: age privacy and visibility

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "viewer-3@example.test")
    void aMemberGetsTheAgeButNeverTheDateOfBirth() throws Exception {
        PublicProfileDTO other = new PublicProfileDTO();
        other.setId(9L);
        other.setAge(36);
        when(userService.getUserById(9L, 3L)).thenReturn(other);

        mockMvc.perform(get("/api/users/9"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.age").value(36))
            .andExpect(jsonPath("$.birthDate").doesNotExist());

        verify(userService, org.mockito.Mockito.never()).getUserById(9L);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR, email = "moderator-3d@example.test")
    void staffGetTheFullProfileOfAnyMember() throws Exception {
        UserProfileDTO full = new UserProfileDTO();
        full.setId(9L);
        full.setAge(36);
        full.setBirthDate(java.time.LocalDate.of(1990, 5, 17));
        when(userService.getUserById(9L)).thenReturn(full);

        mockMvc.perform(get("/api/users/9"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.birthDate").value("1990-05-17"))
            .andExpect(jsonPath("$.age").value(36));

        verify(userService, org.mockito.Mockito.never()).getUserById(anyLong(), anyLong());
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MANAGER, email = "manager-3@example.test")
    void theMemberProfileListIsForMembersOnly() throws Exception {
        mockMvc.perform(get("/api/users/profiles")).andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }

    @Test
    void signupRefusesSomeoneUnder18WithAFieldError() throws Exception {
        String body = """
            {"username":"young_one","email":"young@example.test","password":"Password12345","gender":"FEMALE",
             "birthDate":"%s","latitude":41.0,"longitude":29.0}
            """.formatted(java.time.LocalDate.now().minusYears(18).plusDays(1));

        mockMvc.perform(post("/api/users/signup")
                .with(request -> { request.setRemoteAddr("198.51.100.61"); return request; })
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.birthDate").value("You must be at least 18 years old."));

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "member-3e@example.test")
    void changingTheDateOfBirthIsAFieldError() throws Exception {
        when(userService.updateUser(eq(3L), any(UserUpdateDTO.class)))
            .thenThrow(new FieldValidationException("birthDate", "Your date of birth can't be changed."));

        mockMvc.perform(put("/api/users/profile/3").contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"Ada\",\"gender\":\"FEMALE\",\"birthDate\":\"1980-01-01\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.birthDate").value("Your date of birth can't be changed."));
    }

    // ------------------------------------------------------------------ Phase 8: account deletion

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "deleter-3@example.test")
    void aMemberDeletesTheirOwnAccountWithTheirPassword() throws Exception {
        mockMvc.perform(delete("/api/users/3").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"Password12345\"}"))
            .andExpect(status().isNoContent());

        verify(userService).deleteUser(3L, "Password12345");
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "deleter-3b@example.test")
    void deletionWithoutAPasswordOrWithAWrongOneIs400() throws Exception {
        mockMvc.perform(delete("/api/users/3").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.password").exists());

        org.mockito.Mockito.doThrow(new InvalidPasswordException("The password is incorrect."))
            .when(userService).deleteUser(3L, "WrongPassword1");
        mockMvc.perform(delete("/api/users/3").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"WrongPassword1\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR, email = "moderator-del@example.test")
    void nobodyElseCanDeleteAnAccount() throws Exception {
        // A moderator with the same numeric id, and a member with another id.
        mockMvc.perform(delete("/api/users/3").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"Password12345\"}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 4, role = Role.USER, email = "deleter-4@example.test")
    void aMemberCannotDeleteSomeoneElse() throws Exception {
        mockMvc.perform(delete("/api/users/3").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"Password12345\"}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void theByEmailLookupNoLongerExists() throws Exception {
        // Removed in Phase 4 (S5: account enumeration). Unknown paths answer 404 NOT_FOUND, not 500.
        mockMvc.perform(get("/api/users/by-email/someone@example.test"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        verifyNoInteractions(userService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER)
    void userCanUpdateOnlyTheirOwnProfile() throws Exception {
        when(userService.updateUser(eq(3L), any(UserUpdateDTO.class))).thenReturn(new UserProfileDTO());

        mockMvc.perform(put("/api/users/profile/4").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
            .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/users/profile/3").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
            .andExpect(status().isOk());

        verify(userService).updateUser(eq(3L), any(UserUpdateDTO.class));
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR)
    void staffWithTheSameNumericIdCannotUpdateAMembersProfile() throws Exception {
        // Ids collide across the account tables; the role check is what keeps a moderator with id 3 out.
        mockMvc.perform(put("/api/users/profile/3").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
            .andExpect(status().isForbidden());

        verify(userService, org.mockito.Mockito.never()).updateUser(anyLong(), any());
    }
}
