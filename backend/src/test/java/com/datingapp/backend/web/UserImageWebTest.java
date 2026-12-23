package com.datingapp.backend.web;

import com.datingapp.backend.controller.UserImageController;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.service.MemberVisibilityService;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Phase 6a: a member's photos follow the same visibility as their profile; /me/images is members only. */
@WebMvcTest(UserImageController.class)
@SecuredWebMvcTest
class UserImageWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserImageService userImageService;

    @MockitoBean
    private MemberVisibilityService memberVisibilityService;

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "viewer-img@example.test")
    void aMemberCannotSeeThePhotosOfSomeoneHiddenFromThem() throws Exception {
        when(memberVisibilityService.requireVisible(9L, 3L)).thenThrow(new UserNotFoundException("User not found with id: 9"));

        mockMvc.perform(get("/api/users/9/images"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

        verifyNoInteractions(userImageService);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.USER, email = "viewer-img2@example.test")
    void aMemberSeesThePhotosOfSomeoneVisible() throws Exception {
        when(userImageService.findByUserId(9L)).thenReturn(List.of());

        mockMvc.perform(get("/api/users/9/images")).andExpect(status().isOk());

        verify(memberVisibilityService).requireVisible(9L, 3L);
    }

    @Test
    @WithMockAccount(id = 3, role = Role.MODERATOR, email = "moderator-img@example.test")
    void staffSeeAnyMembersApprovedPhotosButHaveNoMeImages() throws Exception {
        when(userImageService.findByUserId(9L)).thenReturn(List.of());

        mockMvc.perform(get("/api/users/9/images")).andExpect(status().isOk());
        verify(memberVisibilityService, never()).requireVisible(anyLong(), anyLong());

        // A moderator's id 3 would otherwise name member 3's photos.
        mockMvc.perform(get("/api/users/me/images")).andExpect(status().isForbidden());
        verify(userImageService, never()).findByUserId(3L);
    }
}
