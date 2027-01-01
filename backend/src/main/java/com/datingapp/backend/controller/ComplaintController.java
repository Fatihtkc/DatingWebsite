package com.datingapp.backend.controller;

import com.datingapp.backend.dto.complaint.ComplaintCreateDTO;
import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.dto.complaint.ComplaintResolveDTO;
import com.datingapp.backend.enums.ComplaintCategory;
import com.datingapp.backend.enums.ComplaintStatus;
import com.datingapp.backend.dto.complaint.ChatPhotoReportDTO;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ComplaintService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/complaints")
@RequiredArgsConstructor
public class ComplaintController {

    private final ComplaintService compService;

    /**
     * Newest first; F11: optional status OPEN or RESOLVED, V14: optional category PROFILE or CHAT_PHOTO (anything
     * else 400 INVALID_REQUEST), every evidence image.
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('MODERATOR','MANAGER')")
    public ResponseEntity<Page<ComplaintDTO>> listAllComplaints(@RequestParam(required = false) ComplaintStatus status,
            @RequestParam(required = false) ComplaintCategory category,
            @PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(compService.getComplaints(status, category, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('MODERATOR','MANAGER')")
    public ResponseEntity<ComplaintDTO> getComplaintById(@PathVariable Long id){

        return ResponseEntity.ok(compService.getComplaint(id));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<ComplaintDTO> createComplaint(@RequestPart("data") @Valid ComplaintCreateDTO dto,
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestPart(value = "images", required = false) List<MultipartFile> files){

        ComplaintDTO createdComplaint = compService.createComplaint(principal.getId(), dto, files);

        return ResponseEntity.status(HttpStatus.CREATED).body(createdComplaint);
    }

    /**
     * V14: the recipient reports a chat photo. 201 with the complaint (category CHAT_PHOTO, a copy of the photo as
     * evidence). 404 when the caller is not in the conversation, a block exists either way, or the message is not a
     * photo of it; 400 for one's own photo; 409 when this member already reported it.
     */
    @PostMapping(value = "/chat-photo", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<ComplaintDTO> reportChatPhoto(@RequestBody @Valid ChatPhotoReportDTO dto,
        @AuthenticationPrincipal CustomUserDetails principal){

        ComplaintDTO created = compService.reportChatPhoto(principal.getId(), dto.getConversationId(), dto.getMessageId(), dto.getReason());

        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** F11: resolves the complaint (200 with it). MODERATOR only, like dismissing. Resolving twice keeps the first. */
    @PutMapping("/{id}/resolve")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<ComplaintDTO> resolveComplaint(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails principal,
            @RequestBody(required = false) @Valid ComplaintResolveDTO dto){

        return ResponseEntity.ok(compService.resolveComplaint(id, principal, dto != null ? dto.getNote() : null));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Void> deleteComplaint(@PathVariable Long id){

        compService.deleteComplaint(id);

        return ResponseEntity.noContent().build();
    }
}
