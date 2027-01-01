package com.datingapp.backend.service.impl;

import com.datingapp.backend.exception.BadRequestException;

import com.datingapp.backend.repository.MessageRepository;
import com.datingapp.backend.service.FileDeletionService;

import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserBlock;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.model.Conversation;
import com.datingapp.backend.records.ConversationsDeletedEvent;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.repository.MatchRepository;
import com.datingapp.backend.repository.UserLikeRepository;
import com.datingapp.backend.repository.UserBlockRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.UserBlockService;
import com.datingapp.backend.service.UserImageService;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor 
public class UserBlockServiceImpl implements UserBlockService {

    private final UserBlockRepository blockRepository;
    private final UserRepository userRepository;
    private final MatchRepository matchRepository;
    private final UserLikeRepository likeRepository;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final FileDeletionService fileDeletionService;
    private final ApplicationEventPublisher eventPublisher;
    private final UserImageService userImageService;
    private final UserMapper userMapper;

    @Override
    @Transactional
    public void blockUser(Long blockerId, Long blockedId){

        if (blockerId.equals(blockedId)){
            throw new BadRequestException("You cannot block yourself.");
        }

        if (blockRepository.findByBlockerIdAndBlockedId(blockerId, blockedId).isPresent()){
            return;
        }

        User blocker = userRepository.findById(blockerId).orElseThrow(() -> new UserNotFoundException("User not found: " + blockerId));
        User blocked = userRepository.findById(blockedId).orElseThrow(() -> new UserNotFoundException("User not found: " + blockedId));

        UserBlock block = new UserBlock();
        block.setBlocker(blocker);
        block.setBlocked(blocked);
        block.setBlockedAt(LocalDateTime.now());
        blockRepository.save(block);

        // Phase 9 (root F7): a block ends everything between the two, in this transaction: the match, both likes
        // (so nothing comes back after an unblock) and the conversation with its messages, for both sides. After
        // the commit an open chat view gets the CONVERSATION_DELETED notice (ConversationsDeletedListener).
        Long smaller = Math.min(blockerId, blockedId);
        Long larger = Math.max(blockerId, blockedId);
        List<Long> conversationIds = conversationRepository.findByUser1IdAndUser2Id(smaller, larger)
            .map(Conversation::getId).map(List::of).orElse(List.of());

        // F8: chat photos of the conversation (both people's) go with it, through the outbox.
        if (!conversationIds.isEmpty()){
            fileDeletionService.schedule(messageRepository.findImageUrlsByConversationIds(conversationIds));
        }

        matchRepository.deleteBetween(blockerId, blockedId);
        likeRepository.deleteBetween(blockerId, blockedId);
        conversationRepository.deleteBetween(blockerId, blockedId);

        if (!conversationIds.isEmpty()){
            eventPublisher.publishEvent(new ConversationsDeletedEvent(conversationIds));
        }
    }

    @Override
    @Transactional
    public void unblockUser(Long blockerId, Long blockedId){
        blockRepository.deleteByBlockerIdAndBlockedId(blockerId, blockedId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PublicProfileDTO> getBlockedUsers(Long blockerId, Pageable pageable){

        Page<User> users = blockRepository.findBlockedUsers(blockerId, pageable);

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(users.getContent());

        return users.map(user -> userMapper.toPublicDTO(user, imagesByUserId.getOrDefault(user.getId(), List.of())));
    }

    @Override
    public boolean isBlockedBetween(Long userId1, Long userId2){

        return blockRepository.existsBlockBetween(userId1, userId2);
    }
}