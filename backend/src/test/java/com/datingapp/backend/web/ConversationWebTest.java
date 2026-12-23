package com.datingapp.backend.web;

import com.datingapp.backend.controller.ConversationController;
import com.datingapp.backend.dto.message.ConversationSummaryDTO;
import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.ContentPolicyViolationException;
import com.datingapp.backend.exception.MessagingRefusedException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ConversationService;
import com.datingapp.backend.service.MessageService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import com.datingapp.backend.websocket.ConversationBroadcaster;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** F8: the conversation list, unread count, read state and photo endpoints: members only, own data only. */
@WebMvcTest(ConversationController.class)
@SecuredWebMvcTest
class ConversationWebTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private ConversationService conversationService;
    @MockitoBean private MessageService messageService;
    @MockitoBean private ConversationBroadcaster broadcaster;

    private static final MockMultipartFile PHOTO = new MockMultipartFile("image", "p.jpg", "image/jpeg", new byte[]{1});

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void aMemberListsTheirOwnConversationsInTheServersOrder() throws Exception {
        ConversationSummaryDTO summary = new ConversationSummaryDTO(9L, null, null, null, 2, true);
        when(conversationService.listConversations(eq(5L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(summary), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/conversations").param("page", "0").param("size", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].id").value(9))
            .andExpect(jsonPath("$.content[0].unreadCount").value(2))
            .andExpect(jsonPath("$.content[0].matched").value(true))
            .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void theUnreadCountIsABareNumber() throws Exception {
        when(conversationService.countUnreadMessages(5L)).thenReturn(7L);

        mockMvc.perform(get("/api/conversations/unread-count")).andExpect(status().isOk()).andExpect(content().string("7"));
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void markingAsReadAnswers204And404ForSomeoneElsesConversation() throws Exception {
        mockMvc.perform(put("/api/conversations/9/read")).andExpect(status().isNoContent());
        verify(conversationService).markRead(9L, 5L);

        doThrow(new ResourceNotFoundException("Conversation not found")).when(conversationService).markRead(10L, 5L);
        mockMvc.perform(put("/api/conversations/10/read"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void aPhotoIsSavedAndBroadcastOnTheConversationsTopic() throws Exception {
        GetMessageDTO saved = new GetMessageDTO();
        saved.setId(1L);
        saved.setConversationId(9L);
        saved.setContent("/uploads/x.jpg");
        saved.setIsImage(true);
        when(messageService.sendPhoto(argThat((CustomUserDetails p) -> p.getId() == 5L), eq(9L), any())).thenReturn(saved);

        mockMvc.perform(multipart("/api/conversations/9/images").file(PHOTO))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.isImage").value(true));

        verify(broadcaster).send(9L, saved);
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER)
    void aRefusedPhotoIsNotBroadcast() throws Exception {
        when(messageService.sendPhoto(any(), eq(9L), any())).thenThrow(new MessagingRefusedException(MessagingRefusedException.Reason.NOT_MATCHED));
        mockMvc.perform(multipart("/api/conversations/9/images").file(PHOTO))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("MESSAGING_NOT_ALLOWED"));

        when(messageService.sendPhoto(any(), eq(10L), any())).thenThrow(new ContentPolicyViolationException("no"));
        mockMvc.perform(multipart("/api/conversations/10/images").file(PHOTO))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("CONTENT_POLICY_VIOLATION"));

        verify(broadcaster, never()).send(any(), any());
    }

    @Test
    @WithMockAccount(id = 5, role = Role.MODERATOR)
    void staffWithAMembersIdAreRefused() throws Exception {
        mockMvc.perform(get("/api/conversations")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/conversations/unread-count")).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/conversations/9/read")).andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/conversations/9/images").file(PHOTO)).andExpect(status().isForbidden());
        verifyNoInteractions(conversationService, messageService);
    }

    @Test
    void anonymousCallersAreRefused() throws Exception {
        mockMvc.perform(get("/api/conversations")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/conversations/9/read")).andExpect(status().isUnauthorized());
        verifyNoInteractions(conversationService, messageService);
    }
}
