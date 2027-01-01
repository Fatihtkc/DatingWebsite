package com.datingapp.backend.controller;

import com.datingapp.backend.dto.message.EditMessageDTO;
import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.MessageService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @GetMapping("/{conversationId}")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Page<GetMessageDTO>> getChatMessages(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long conversationId, 
            @PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(messageService.getChatMessages(principal, conversationId, pageable));
    }

    /** V15: edit one's own text message. Note the id here is a message id (GET above takes a conversation id). */
    @PutMapping("/{messageId}")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<GetMessageDTO> editMessage(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long messageId,
            @Valid @RequestBody EditMessageDTO body){

        return ResponseEntity.ok(messageService.editMessage(principal, messageId, body.getContent()));
    }

    /** V15: delete one's own message (soft delete). 204, also when it was already deleted. */
    @DeleteMapping("/{messageId}")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> deleteMessage(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long messageId){

        messageService.deleteMessage(principal, messageId);
        return ResponseEntity.noContent().build();
    }
}

