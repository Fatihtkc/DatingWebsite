package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.model.Conversation;
import com.datingapp.backend.model.Message;
import com.datingapp.backend.repository.ComplaintImageRepository;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.repository.MessageRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserImageRepository;
import com.datingapp.backend.security.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static com.datingapp.backend.service.MediaAccessService.Access.DENIED;
import static com.datingapp.backend.service.MediaAccessService.Access.PRIVATE;
import static com.datingapp.backend.service.MediaAccessService.Access.PUBLIC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Phase 7: the owner's access policy for every kind of stored upload, per kind of viewer. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MediaAccessServiceImplTest {

    private static final String NAME = "3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg";
    private static final String URL = "/uploads/" + NAME;

    private static final CustomUserDetails OWNER = new CustomUserDetails(5L, "owner@example.test", "x", Role.USER, false);
    private static final CustomUserDetails OTHER_MEMBER = new CustomUserDetails(6L, "other@example.test", "x", Role.USER, false);
    /** Same numeric id as the owner, another table: must not count as the owner. */
    private static final CustomUserDetails MODERATOR_5 = new CustomUserDetails(5L, "mod@example.test", "x", Role.MODERATOR, false);
    private static final CustomUserDetails MANAGER = new CustomUserDetails(1L, "mgr@example.test", "x", Role.MANAGER, false);

    @Mock private UserImageRepository userImageRepository;
    @Mock private ComplaintImageRepository complaintImageRepository;
    @Mock private com.datingapp.backend.repository.ProfileVerificationRepository verificationRepository;
    @Mock private ModeratorRepository moderatorRepository;
    @Mock private ManagerRepository managerRepository;
    @Mock private MessageRepository messageRepository;
    @Mock private ConversationRepository conversationRepository;

    @InjectMocks
    private MediaAccessServiceImpl service;

    @Test
    void aChatPhotoIsForTheMembersOfItsConversationOnly(){
        Conversation conversation = new Conversation();
        conversation.setId(9L);
        Message message = new Message();
        message.setConversation(conversation);
        when(messageRepository.findByImageUrl(URL)).thenReturn(Optional.of(message));
        when(conversationRepository.existsAccessibleByIdAndUserId(9L, 5L)).thenReturn(true);

        assertThat(service.accessTo(NAME, OWNER)).as("a member of the conversation").isEqualTo(PRIVATE);
        assertThat(service.accessTo(NAME, OTHER_MEMBER)).as("not a member, or across a block").isEqualTo(DENIED);
        assertThat(service.accessTo(NAME, MODERATOR_5)).as("staff with a member's id").isEqualTo(DENIED);
        assertThat(service.accessTo(NAME, MANAGER)).isEqualTo(DENIED);
        assertThat(service.accessTo(NAME, null)).isEqualTo(DENIED);
    }

    @Test
    void anApprovedMemberPhotoIsPublic(){
        memberPhoto(ModerationStatus.APPROVED);

        assertThat(service.accessTo(NAME, null)).isEqualTo(PUBLIC);
        assertThat(service.accessTo(NAME, OTHER_MEMBER)).isEqualTo(PUBLIC);
    }

    @Test
    void aPendingMemberPhotoIsForItsOwnerAndStaffOnly(){
        memberPhoto(ModerationStatus.PENDING);

        assertThat(service.accessTo(NAME, OWNER)).isEqualTo(PRIVATE);
        assertThat(service.accessTo(NAME, MODERATOR_5)).as("staff (not because of the same id)").isEqualTo(PRIVATE);
        assertThat(service.accessTo(NAME, MANAGER)).isEqualTo(PRIVATE);
        assertThat(service.accessTo(NAME, OTHER_MEMBER)).isEqualTo(DENIED);
        assertThat(service.accessTo(NAME, null)).isEqualTo(DENIED);
    }

    @Test
    void aRejectedMemberPhotoIsForNobody(){
        memberPhoto(ModerationStatus.REJECTED);

        assertThat(service.accessTo(NAME, OWNER)).isEqualTo(DENIED);
        assertThat(service.accessTo(NAME, MANAGER)).isEqualTo(DENIED);
    }

    @Test
    void complaintEvidenceIsForStaffOnly(){
        noMemberPhoto();
        when(complaintImageRepository.existsByImageUrl(URL)).thenReturn(true);

        assertThat(service.accessTo(NAME, MODERATOR_5)).isEqualTo(PRIVATE);
        assertThat(service.accessTo(NAME, MANAGER)).isEqualTo(PRIVATE);
        assertThat(service.accessTo(NAME, OWNER)).isEqualTo(DENIED);
        assertThat(service.accessTo(NAME, null)).isEqualTo(DENIED);
    }

    @Test
    void aStaffPhotoIsForAnySignedInAccount(){
        noMemberPhoto();
        when(complaintImageRepository.existsByImageUrl(URL)).thenReturn(false);
        when(moderatorRepository.existsByImageUrl(URL)).thenReturn(true);

        assertThat(service.accessTo(NAME, OTHER_MEMBER)).isEqualTo(PRIVATE);
        assertThat(service.accessTo(NAME, null)).isEqualTo(DENIED);
    }

    @Test
    void aFileNoRowRefersToIsForNobody(){
        noMemberPhoto();
        when(complaintImageRepository.existsByImageUrl(anyString())).thenReturn(false);
        when(moderatorRepository.existsByImageUrl(anyString())).thenReturn(false);
        when(managerRepository.existsByImageUrl(anyString())).thenReturn(false);

        assertThat(service.accessTo(NAME, MANAGER)).isEqualTo(DENIED);
    }

    @Test
    void namesThatAreNotOursAreRefusedWithoutAnyLookup(){
        assertThat(service.accessTo("../application.properties", MANAGER)).isEqualTo(DENIED);
        assertThat(service.accessTo("passwd", MANAGER)).isEqualTo(DENIED);
        verifyNoInteractions(userImageRepository, complaintImageRepository, moderatorRepository, managerRepository);
    }

    private void memberPhoto(ModerationStatus status){
        User owner = new User();
        owner.setId(5L);
        UserImage photo = new UserImage();
        photo.setUser(owner);
        photo.setImageUrl(URL);
        photo.setModerationStatus(status);
        when(userImageRepository.findFirstByImageUrl(URL)).thenReturn(Optional.of(photo));
    }

    private void noMemberPhoto(){
        when(userImageRepository.findFirstByImageUrl(URL)).thenReturn(Optional.empty());
    }
}
