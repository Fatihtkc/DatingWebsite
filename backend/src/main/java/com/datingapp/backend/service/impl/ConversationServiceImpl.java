package com.datingapp.backend.service.impl;

import com.datingapp.backend.exception.BadRequestException;

import com.datingapp.backend.exception.ResourceNotFoundException;

import com.datingapp.backend.model.Conversation;
import com.datingapp.backend.dto.message.ConversationDTO;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.repository.UserBlockRepository;
import com.datingapp.backend.service.ConversationCreatorService;
import com.datingapp.backend.service.ConversationService;
import com.datingapp.backend.service.MatchService;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.datingapp.backend.dto.message.ConversationSummaryDTO;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.Message;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.records.ConversationReadEvent;
import com.datingapp.backend.repository.MatchRepository;
import com.datingapp.backend.repository.MessageRepository;
import com.datingapp.backend.service.UserImageService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Conversation access (Phase 9):
 *  - matched: open (get or create), read and send;
 *  - unmatched, no block: an existing conversation can be opened and read, but not written to (read-only;
 *    sending checks the match in MessageServiceImpl.saveMessage), and no new one is created;
 *  - a block either way: unreachable everywhere (opening 400, history 404, STOMP SUBSCRIBE refused). Blocks
 *    made since Phase 9 delete the conversation; this rule also covers ones left from before.
 */
@Service
@RequiredArgsConstructor
public class ConversationServiceImpl implements ConversationService {

    private final ConversationRepository conversationRepository;
    private final UserBlockRepository blockRepository;
    private final MatchService matchService;
    private final ConversationCreatorService creator;
    private final MessageRepository messageRepository;
    private final MatchRepository matchRepository;
    private final UserImageService userImageService;
    private final UserMapper userMapper;
    private final ApplicationEventPublisher events;


    @Override
    @Transactional
    public ConversationDTO getOrCreateConversation(Long userAId, Long userBId){

        Long user1Id = Math.min(userAId, userBId);
        Long user2Id = Math.max(userAId, userBId);

        if(!matchService.isMatched(user1Id, user2Id)){
            // Read-only access to an earlier conversation after an unmatch; never across a block.
            Optional<ConversationDTO> existing = blockRepository.existsBlockBetween(user1Id, user2Id)
                ? Optional.empty()
                : creator.find(user1Id, user2Id);
            return existing.orElseThrow(() -> new BadRequestException("You can only message people you are matched with."));
        }

        try {
            return creator.findOrCreate(user1Id, user2Id);
        } catch (DataIntegrityViolationException e) {
            return creator.find(user1Id, user2Id).orElseThrow(() -> e);
        }
    }

    @Override
    public Conversation getConversationForUser(Long conversationId, Long userId){

        // Phase 8: 404 both for a conversation that no longer exists (for example deleted with an account) and for
        // one the caller is not part of, so neither reveals that the other exists. Was 400 before.
        Conversation conversation = conversationRepository
            .findById(conversationId)
            .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));

        Long user1Id = conversation.getUser1().getId();
        Long user2Id = conversation.getUser2().getId();

        if(!user1Id.equals(userId) && !user2Id.equals(userId)){
            throw new ResourceNotFoundException("Conversation not found");
        }

        // Phase 9: a block either way makes it unreachable, with the same answer.
        if(blockRepository.existsBlockBetween(user1Id, user2Id)){
            throw new ResourceNotFoundException("Conversation not found");
        }

        return conversation;
    }


    @Override
    @Transactional(readOnly = true)
    public Page<ConversationSummaryDTO> listConversations(Long userId, Pageable pageable){
        // The query fixes the order (most recently active first); a client sort is ignored.
        Page<Conversation> page = conversationRepository.findVisibleByUserId(userId,
            PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        if (page.isEmpty()){
            return new PageImpl<>(List.of(), page.getPageable(), page.getTotalElements());
        }

        List<Long> ids = page.getContent().stream().map(Conversation::getId).toList();
        List<User> others = page.getContent().stream().map(c -> other(c, userId)).toList();
        Set<Long> otherIds = others.stream().map(User::getId).collect(Collectors.toSet());

        Map<Long, Message> latest = messageRepository.findLatestByConversationIds(ids).stream()
            .collect(Collectors.toMap(m -> m.getConversation().getId(), Function.identity()));
        Map<Long, Long> unread = messageRepository.countUnreadByConversation(ids, userId).stream()
            .collect(Collectors.toMap(row -> ((Number) row[0]).longValue(), row -> ((Number) row[1]).longValue()));
        Set<Long> matched = new HashSet<>(matchRepository.findMatchedAmong(userId, otherIds));
        Map<Long, List<UserImage>> images = userImageService.loadApprovedImages(others);

        return page.map(conversation -> {
            User other = other(conversation, userId);
            Message last = latest.get(conversation.getId());
            return new ConversationSummaryDTO(
                conversation.getId(),
                userMapper.toPublicDTO(other, images.getOrDefault(other.getId(), List.of())),
                last == null ? null : preview(last),
                conversation.getLastMessageAt(),
                unread.getOrDefault(conversation.getId(), 0L),
                matched.contains(other.getId()));
        });
    }

    @Override
    @Transactional(readOnly = true)
    public long countUnreadMessages(Long userId){
        return messageRepository.countUnreadForReader(userId);
    }

    @Override
    @Transactional
    public void markRead(Long conversationId, Long readerId){
        // Same lock order as sending: the conversation row first, then its messages.
        conversationRepository.findByIdForUpdate(conversationId);
        Conversation conversation = getConversationForUser(conversationId, readerId);
        int changed = messageRepository.markReadBy(conversationId, readerId);
        // The bulk update cleared the persistence context: reload before writing the flag.
        Conversation fresh = conversationRepository.findById(conversationId).orElse(conversation);
        if (fresh.getUser1().getId().equals(readerId)){
            fresh.setUser1HasUnread(false);
        } else {
            fresh.setUser2HasUnread(false);
        }
        conversationRepository.save(fresh);
        if (changed > 0){
            messageRepository.findLastReceivedId(conversationId, readerId)
                .ifPresent(lastId -> events.publishEvent(new ConversationReadEvent(conversationId, readerId, lastId)));
        }
    }

    private static User other(Conversation conversation, Long userId){
        return conversation.getUser1().getId().equals(userId) ? conversation.getUser2() : conversation.getUser1();
    }

    private static ConversationSummaryDTO.LastMessageDTO preview(Message message){
        boolean deleted = message.isDeleted();
        boolean image = !deleted && Boolean.TRUE.equals(message.getIsImage());
        String text = image || deleted ? "" : message.getContent();
        if (text.codePointCount(0, text.length()) > ConversationSummaryDTO.PREVIEW_LENGTH){
            text = text.substring(0, text.offsetByCodePoints(0, ConversationSummaryDTO.PREVIEW_LENGTH)); // never splits an emoji
        }
        return new ConversationSummaryDTO.LastMessageDTO(message.getId(), message.getSender().getId(), text, image, message.getSentAt(), deleted);
    }
}
