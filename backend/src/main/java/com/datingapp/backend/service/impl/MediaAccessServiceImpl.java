package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.VerificationStatus;
import com.datingapp.backend.repository.ProfileVerificationRepository;
import com.datingapp.backend.model.Message;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.repository.MessageRepository;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.media.MediaUrls;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.repository.ComplaintImageRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserImageRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.MediaAccessService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MediaAccessServiceImpl implements MediaAccessService {

    private final UserImageRepository userImageRepository;
    private final ComplaintImageRepository complaintImageRepository;
    private final ProfileVerificationRepository verificationRepository;
    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;
    private final MessageRepository messageRepository;
    private final ConversationRepository conversationRepository;

    @Override
    @Transactional(readOnly = true)
    public Access accessTo(String fileName, CustomUserDetails viewer){

        if (!MediaUrls.isStoredFileName(fileName)){
            return Access.DENIED;
        }
        String url = MediaUrls.forFileName(fileName);

        Optional<UserImage> memberPhoto = userImageRepository.findFirstByImageUrl(url);
        if (memberPhoto.isPresent()){
            UserImage photo = memberPhoto.get();
            return switch (photo.getModerationStatus()){
                case APPROVED -> Access.PUBLIC;
                case PENDING -> isStaff(viewer) || isOwner(viewer, photo) ? Access.PRIVATE : Access.DENIED;
                case REJECTED -> Access.DENIED;
            };
        }

        // F8: a chat photo is for the two members of its conversation, while it is reachable (no block).
        Optional<Message> chatPhoto = messageRepository.findByImageUrl(url);
        if (chatPhoto.isPresent()){
            return isMember(viewer) && conversationRepository.existsAccessibleByIdAndUserId(chatPhoto.get().getConversation().getId(), viewer.getId())
                ? Access.PRIVATE : Access.DENIED;
        }

        if (complaintImageRepository.existsByImageUrl(url)){
            return isStaff(viewer) ? Access.PRIVATE : Access.DENIED;
        }

        // V19: a verification selfie, for staff only and only until the decision; not even its owner needs it again.
        if (verificationRepository.existsBySelfieUrlAndStatus(url, VerificationStatus.PENDING)){
            return isStaff(viewer) ? Access.PRIVATE : Access.DENIED;
        }

        if (moderatorRepository.existsByImageUrl(url) || managerRepository.existsByImageUrl(url)){
            return viewer != null ? Access.PRIVATE : Access.DENIED;
        }

        return Access.DENIED;
    }

    private static boolean isStaff(CustomUserDetails viewer){
        return viewer != null && (viewer.getRole() == Role.MODERATOR || viewer.getRole() == Role.MANAGER);
    }

    // Ids collide across the account tables: membership needs the USER role too.
    private static boolean isMember(CustomUserDetails viewer){
        return viewer != null && viewer.getRole() == Role.USER;
    }

    // Ids collide across the account tables: the owner check needs the USER role too.
    private static boolean isOwner(CustomUserDetails viewer, UserImage photo){
        return viewer != null && viewer.getRole() == Role.USER && photo.getUser() != null
            && photo.getUser().getId().equals(viewer.getId());
    }
}
