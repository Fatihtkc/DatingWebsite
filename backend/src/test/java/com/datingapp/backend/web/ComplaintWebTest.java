package com.datingapp.backend.web;

import com.datingapp.backend.enums.ComplaintResolution;
import com.datingapp.backend.controller.ComplaintController;
import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.enums.ComplaintCategory;
import com.datingapp.backend.enums.ComplaintStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ComplaintService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** F11: resolving complaints is for moderators; the status filter; a self-report answers on the field. */
@WebMvcTest(ComplaintController.class)
@SecuredWebMvcTest
class ComplaintWebTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private ComplaintService complaintService;

    @Test
    @WithMockAccount(id = 7, role = Role.MODERATOR)
    void aModeratorResolvesAComplaintWithAnOutcome() throws Exception {
        ComplaintDTO resolved = new ComplaintDTO();
        resolved.setId(3L);
        resolved.setStatus(ComplaintStatus.RESOLVED);
        when(complaintService.resolveComplaint(eq(3L), any(), eq(ComplaintResolution.NO_VIOLATION))).thenReturn(resolved);

        mockMvc.perform(put("/api/complaints/3/resolve").contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"NO_VIOLATION\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RESOLVED"));

        verify(complaintService).resolveComplaint(eq(3L), argThat((CustomUserDetails staff) -> staff.getId() == 7L && staff.getRole() == Role.MODERATOR), eq(ComplaintResolution.NO_VIOLATION));
    }

    @Test
    @WithMockAccount(id = 7, role = Role.MODERATOR)
    void anOutcomeFromTheListIsRequired() throws Exception {
        mockMvc.perform(put("/api/complaints/3/resolve").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.resolution").exists());
        mockMvc.perform(put("/api/complaints/3/resolve").contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"my own words\"}"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(complaintService);
    }

    @Test
    @WithMockAccount(id = 7, role = Role.MANAGER)
    void managersAndMembersCannotResolve() throws Exception {
        mockMvc.perform(put("/api/complaints/3/resolve").contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"DUPLICATE\"}")).andExpect(status().isForbidden());
        verifyNoInteractions(complaintService);
    }

    @Test
    @WithMockAccount(id = 7, role = Role.USER)
    void aMemberCannotResolveEither() throws Exception {
        mockMvc.perform(put("/api/complaints/3/resolve").contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"DUPLICATE\"}")).andExpect(status().isForbidden());
        verifyNoInteractions(complaintService);
    }

    @Test
    @WithMockAccount(id = 7, role = Role.MANAGER)
    void staffFilterTheListByStatusAndUnknownStatusesAreRefused() throws Exception {
        when(complaintService.getComplaints(eq(ComplaintStatus.OPEN), isNull(), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/complaints").param("status", "OPEN")).andExpect(status().isOk());
        verify(complaintService).getComplaints(eq(ComplaintStatus.OPEN), isNull(), any(Pageable.class));

        mockMvc.perform(get("/api/complaints").param("status", "CLOSED"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @WithMockAccount(id = 7, role = Role.MANAGER)
    void staffFilterTheListByCategoryAndUnknownCategoriesAreRefused() throws Exception {
        when(complaintService.getComplaints(isNull(), eq(ComplaintCategory.CHAT_PHOTO), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/complaints").param("category", "CHAT_PHOTO")).andExpect(status().isOk());
        verify(complaintService).getComplaints(isNull(), eq(ComplaintCategory.CHAT_PHOTO), any(Pageable.class));

        mockMvc.perform(get("/api/complaints").param("category", "PHOTO"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @WithMockAccount(id = 7, role = Role.USER)
    void aMemberReportsAChatPhotoAsThemselves() throws Exception {
        ComplaintDTO created = new ComplaintDTO();
        created.setId(9L);
        created.setCategory(ComplaintCategory.CHAT_PHOTO);
        when(complaintService.reportChatPhoto(7L, 3L, 5L, "rude")).thenReturn(created);

        mockMvc.perform(post("/api/complaints/chat-photo").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":3,\"messageId\":5,\"reason\":\"rude\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.category").value("CHAT_PHOTO"));
        verify(complaintService).reportChatPhoto(7L, 3L, 5L, "rude");
    }

    @Test
    @WithMockAccount(id = 7, role = Role.USER)
    void aChatPhotoReportNeedsTheConversationAndTheMessage() throws Exception {
        mockMvc.perform(post("/api/complaints/chat-photo").contentType(MediaType.APPLICATION_JSON).content("{\"messageId\":5}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.conversationId").exists());
        verifyNoInteractions(complaintService);
    }

    @Test
    @WithMockAccount(id = 7, role = Role.MODERATOR)
    void staffCannotReportChatPhotos() throws Exception {
        mockMvc.perform(post("/api/complaints/chat-photo").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":3,\"messageId\":5}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(complaintService);
    }

    @Test
    @WithMockAccount(id = 7, role = Role.USER)
    void aSelfReportAnswersOnTheComplainedIdField() throws Exception {
        when(complaintService.createComplaint(eq(7L), any(), any())).thenThrow(new FieldValidationException("complainedId", "You can't report yourself."));
        MockMultipartFile data = new MockMultipartFile("data", "", "application/json",
            "{\"complainedId\":7,\"reason\":\"a reason that is long enough\"}".getBytes());

        mockMvc.perform(multipart("/api/complaints").file(data))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.complainedId").value("You can't report yourself."));
    }
}
