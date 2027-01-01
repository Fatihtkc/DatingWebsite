package com.datingapp.backend.web;

import com.datingapp.backend.controller.MessageController;
import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.service.MessageService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** V15: PUT and DELETE /api/messages/{messageId}: the contract, the validation and who is admitted. */
@WebMvcTest(MessageController.class)
@SecuredWebMvcTest
class MessageChangeWebTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private MessageService messageService;

    @Test
    @WithMockAccount(id = 7, role = Role.USER, email = "v15-a@example.test")
    void aMemberEditsWithAJsonBodyAndGetsTheMessageBack() throws Exception {
        GetMessageDTO dto = new GetMessageDTO();
        dto.setId(42L);
        dto.setContent("new text");
        dto.setEditedAt(LocalDateTime.of(2026, 12, 22, 10, 0));
        when(messageService.editMessage(any(), eq(42L), eq("new text"))).thenReturn(dto);

        mockMvc.perform(put("/api/messages/42").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"new text\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content").value("new text"))
            .andExpect(jsonPath("$.editedAt").exists())
            .andExpect(jsonPath("$.deleted").value(false));
    }

    @Test
    @WithMockAccount(id = 7, role = Role.USER, email = "v15-b@example.test")
    void anEmptyOrTooLongTextIsRefusedBeforeTheService() throws Exception {
        mockMvc.perform(put("/api/messages/42").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"  \"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.content").exists());
        mockMvc.perform(put("/api/messages/42").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + "x".repeat(2001) + "\"}"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(messageService);
    }

    @Test
    @WithMockAccount(id = 7, role = Role.USER, email = "v15-c@example.test")
    void someoneElsesMessageIs403AndADeletedOneIs409() throws Exception {
        when(messageService.editMessage(any(), eq(5L), any())).thenThrow(new AccessDeniedException("not yours"));
        when(messageService.editMessage(any(), eq(6L), any())).thenThrow(new ConflictException("This message was deleted."));
        doThrow(new AccessDeniedException("not yours")).when(messageService).deleteMessage(any(), eq(5L));

        mockMvc.perform(put("/api/messages/5").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"x\"}"))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(put("/api/messages/6").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"x\"}"))
            .andExpect(status().isConflict());
        mockMvc.perform(delete("/api/messages/5")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockAccount(id = 7, role = Role.USER, email = "v15-d@example.test")
    void aMemberDeletesAndGets204() throws Exception {
        mockMvc.perform(delete("/api/messages/42")).andExpect(status().isNoContent());
        verify(messageService).deleteMessage(any(), eq(42L));
    }

    @Test
    @WithMockAccount(id = 7, role = Role.MODERATOR, email = "v15-mod@example.test")
    void staffCannotChangeMessages() throws Exception {
        mockMvc.perform(put("/api/messages/42").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"x\"}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/messages/42")).andExpect(status().isForbidden());
        verifyNoInteractions(messageService);
    }

    @Test
    void anonymousIs401() throws Exception {
        mockMvc.perform(delete("/api/messages/42")).andExpect(status().isUnauthorized());
    }
}
