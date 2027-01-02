package com.datingapp.backend.service;

import com.datingapp.backend.dto.complaint.ComplaintCreateDTO;
import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.enums.ComplaintStatus;
import com.datingapp.backend.security.CustomUserDetails;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

public interface ComplaintService {

    /** Every status. */
    default Page<ComplaintDTO> getAllComplaints(Pageable pageable){
        return getComplaints(null, null, pageable);
    }

    /** F11: newest first, optionally one status (null: all), each with every evidence image. */
    default Page<ComplaintDTO> getComplaints(ComplaintStatus status, Pageable pageable){
        return getComplaints(status, null, pageable);
    }

    /** V14: the same, optionally one category (null: all). */
    Page<ComplaintDTO> getComplaints(ComplaintStatus status, com.datingapp.backend.enums.ComplaintCategory category, Pageable pageable);

    ComplaintDTO getComplaint(Long id);

    /**
     * V14: the recipient of a chat photo reports it. The caller must be a member of the conversation and not
     * blocked either way (404 otherwise, like the history); the message must be a photo in that conversation (404);
     * one's own photo is 400; a second report of the same photo by the same member is 409. A copy of the photo is
     * kept as staff-only evidence, so the report survives a later block or account deletion. Allowed in a
     * read-only (unmatched) conversation.
     */
    ComplaintDTO reportChatPhoto(Long reporterId, Long conversationId, Long messageId, String reason);

    /**
     * A member reports another member. 400 VALIDATION_FAILED on complainedId for oneself (F11), 404 for a member
     * that does not exist or was deleted. Reporting does not need visibility: people report after blocking.
     */
    ComplaintDTO createComplaint(Long complainantId, ComplaintCreateDTO dto, List<MultipartFile> files);

    /**
     * F11: marks the complaint RESOLVED by this staff account, with its outcome. Resolving one that is
     * already resolved changes nothing (the first resolution stays). 404 when it does not exist. The evidence
     * is kept (staff can still open it); only deleting the complaint deletes the files.
     */
    ComplaintDTO resolveComplaint(Long id, CustomUserDetails staff, com.datingapp.backend.enums.ComplaintResolution resolution);

    void deleteComplaint(Long id);
}
