package com.datingapp.backend.controller;

import com.datingapp.backend.dto.message.ConversationDTO;
import com.datingapp.backend.dto.message.ConversationSummaryDTO;
import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ConversationService;
import com.datingapp.backend.service.MessageService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;
    private final MessageService messageService;
    private final com.datingapp.backend.websocket.ConversationBroadcaster broadcaster;

    /** Get or create the conversation with another member (by their user id); returns its id. */
    @PostMapping("/{userId}")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Long> createOrGetConversation(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long userId){

        ConversationDTO conversation = conversationService.getOrCreateConversation( principal.getId(), userId);

        return ResponseEntity.ok(conversation.getId());
    }

    /** F8: the caller's conversations, most recently active first, with the other member, a preview and unread counts. */
    @GetMapping
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Page<ConversationSummaryDTO>> listConversations(@AuthenticationPrincipal CustomUserDetails principal,
            @PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(conversationService.listConversations(principal.getId(), pageable));
    }

    /** F8: unread messages over every conversation the caller can reach (a bare number). */
    @GetMapping("/unread-count")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Long> unreadCount(@AuthenticationPrincipal CustomUserDetails principal){

        return ResponseEntity.ok(conversationService.countUnreadMessages(principal.getId()));
    }

    /** F8: marks the other member's messages in this conversation as read (204). 404 like the history. */
    @PutMapping("/{conversationId}/read")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> markRead(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long conversationId){

        conversationService.markRead(conversationId, principal.getId());

        return ResponseEntity.noContent().build();
    }

    /**
     * F8: sends a photo (multipart part {@code image}, JPG or PNG). 201 with the saved message, which is also
     * broadcast on the conversation's topic (after the commit: the service is the transaction). Only a photo the
     * automatic check approves is accepted (422 CONTENT_POLICY_VIOLATION otherwise).
     */
    @PostMapping(value = "/{conversationId}/images", consumes = "multipart/form-data")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<GetMessageDTO> sendPhoto(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long conversationId,
            @RequestPart("image") MultipartFile image){

        GetMessageDTO saved = messageService.sendPhoto(principal, conversationId, image);

        broadcaster.send(saved.getConversationId(), saved);

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }
}
