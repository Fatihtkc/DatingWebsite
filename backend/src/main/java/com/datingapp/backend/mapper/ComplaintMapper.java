package com.datingapp.backend.mapper;

import java.util.List;

import org.springframework.stereotype.Component;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.enums.ComplaintCategory;
import com.datingapp.backend.enums.ComplaintStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.projection.ComplaintProjection;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class ComplaintMapper {

    /** Without evidence images (kept for callers that do not load them). */
    public ComplaintDTO toDTO(ComplaintProjection projection){
        return toDTO(projection, List.of());
    }

    /** F11: with every evidence image of the complaint (batch-loaded by the caller). */
    public ComplaintDTO toDTO(ComplaintProjection projection, List<String> evidenceUrls){

        ComplaintDTO dto = new ComplaintDTO();

        dto.setId(projection.getId());
        dto.setReason(projection.getReason());
        dto.setComplaintDate(projection.getComplaintDate());
        dto.setStatus(projection.getStatus() != null ? ComplaintStatus.valueOf(projection.getStatus()) : ComplaintStatus.OPEN);
        dto.setResolvedAt(projection.getResolvedAt());
        dto.setResolvedByType(projection.getResolvedByType() != null ? Role.valueOf(projection.getResolvedByType()) : null);
        dto.setResolvedById(projection.getResolvedById());
        dto.setResolution(projection.getResolution() != null ? com.datingapp.backend.enums.ComplaintResolution.valueOf(projection.getResolution()) : null);
        dto.setResolutionNote(projection.getResolutionNote());
        dto.setCategory(projection.getCategory() != null ? ComplaintCategory.valueOf(projection.getCategory()) : ComplaintCategory.PROFILE);
        dto.setMessageId(projection.getMessageId());
        dto.setImages(evidenceUrls.stream().map(ComplaintMapper::image).toList());

        // A member row can be gone (complaints from before tombstones keep NULL): then that side stays null.
        if (projection.getComplainantId() != null){
            UserAdminDTO complainant = person(projection.getComplainantId(), projection.getComplainantUsername(), projection.getComplainantFirstName(),
                projection.getComplainantLastName(), projection.getComplainantEmail(), projection.getComplainantImageUrl());
            flags(complainant, projection.getComplainantApproved(), projection.getComplainantBanned(),
                projection.getComplainantConfirmed(), projection.getComplainantPersonalityScore());
            dto.setComplainant(complainant);
        }
        if (projection.getComplainedId() != null){
            UserAdminDTO complained = person(projection.getComplainedId(), projection.getComplainedUsername(), projection.getComplainedFirstName(),
                projection.getComplainedLastName(), projection.getComplainedEmail(), projection.getComplainedImageUrl());
            flags(complained, projection.getComplainedApproved(), projection.getComplainedBanned(),
                projection.getComplainedConfirmed(), projection.getComplainedPersonalityScore());
            dto.setComplained(complained);
        }

        return dto;
    }

    private static UserAdminDTO person(Long id, String username, String firstName, String lastName, String email, String imageUrl){
        UserAdminDTO person = new UserAdminDTO();
        person.setId(id);
        person.setUsername(username);
        person.setFirstName(firstName);
        person.setLastName(lastName);
        person.setEmail(email);
        if (imageUrl != null){
            person.setImages(List.of(image(imageUrl)));
        }
        return person;
    }

    /**
     * The member's real moderation flags. They used to be left at their defaults (approved false), so the staff
     * screen showed everyone as awaiting approval and a manager's action from a complaint, which sends all four
     * flags (the former PUT /api/admin/users/{id}), could have un-approved the member.
     */
    private static void flags(UserAdminDTO person, Boolean approved, Boolean banned, Boolean confirmed, Integer personalityScore){
        person.setApproved(Boolean.TRUE.equals(approved));
        person.setBanned(Boolean.TRUE.equals(banned));
        person.setConfirmed(Boolean.TRUE.equals(confirmed));
        person.setPersonalityScore(personalityScore != null ? personalityScore : 0);
    }

    private static ImageDTO image(String url){
        ImageDTO image = new ImageDTO();
        image.setImageUrl(url);
        return image;
    }
}
