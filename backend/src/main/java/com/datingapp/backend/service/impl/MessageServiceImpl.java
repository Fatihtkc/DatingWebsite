package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.exception.BadRequestException;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.listener.MessageChangeListener;
import com.datingapp.backend.records.MessageChangedEvent;
import com.datingapp.backend.repository.NotificationRepository;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.NotificationTexts;
import com.datingapp.backend.exception.MessagingRefusedException;
import com.datingapp.backend.exception.MessagingRefusedException.Reason;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.mapper.MessageMapper;
import com.datingapp.backend.model.Conversation;
import com.datingapp.backend.model.Message;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.ConversationRepository;
import com.datingapp.backend.repository.MessageRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ConversationService;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.MatchService;
import com.datingapp.backend.service.MemberVisibilityService;
import com.datingapp.backend.service.MessageService;
import com.datingapp.backend.service.NotificationService;
import com.datingapp.backend.websocket.WebSocketPresenceRegistry;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class MessageServiceImpl implements MessageService {

    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final MatchService matchService;
    private final ConversationService conversationService;
    private final MemberVisibilityService memberVisibilityService;
    private final MessageMapper messageMapper;
    private final WebSocketPresenceRegistry presenceRegistry;
    private final NotificationService notificationService;
    private final FileStorageService fileStorageService;
    private final FileDeletionService fileDeletionService;
    private final NotificationRepository notificationRepository;
    private final ApplicationEventPublisher events;

    /** V15: what a deleted message's notification says instead of the message. */
    static final String DELETED_NOTICE = "This message was deleted.";

    /** Who sends to whom in which conversation, after every check has passed. */
    private record Send(User sender, Conversation conversation, User receiver){
    }

    @Override
    @Transactional
    public GetMessageDTO saveMessage(CustomUserDetails principal, SendMessageDTO dto){

        if (Boolean.TRUE.equals(dto.getIsImage())){
            // S6/F8: a photo is never typed content; only the photo upload writes one.
            throw new FieldValidationException("isImage", "Photos are sent with the photo upload.");
        }

        Send send = authorize(principal.getId(), dto.getConversationId());
        Message saved = store(send, dto.getContent(), false, null);

        GetMessageDTO result = messageMapper.toDTO(saved);
        result.setClientMessageId(dto.getClientMessageId());
        return result;
    }

    @Override
    @Transactional
    public GetMessageDTO sendPhoto(CustomUserDetails principal, Long conversationId, MultipartFile image){

        // Every rule is checked before anything is written to disk.
        Send send = authorize(principal.getId(), conversationId);
        String url = fileStorageService.storeMessageImage(image).url();
        return messageMapper.toDTO(store(send, url, true, url));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<GetMessageDTO> getChatMessages(CustomUserDetails principal, Long conversationId, Pageable pageable){

        Long userId = principal.getId();

        conversationService.getConversationForUser(conversationId, userId);

        return messageRepository.findByConversationIdOrderBySentAtDesc(conversationId, pageable).map(messageMapper::toDTO);
    }

    @Override
    @Transactional
    public GetMessageDTO editMessage(CustomUserDetails principal, Long messageId, String content){

        Message message = ownMessageForChange(principal.getId(), messageId);
        if (message.isDeleted()){
            throw new ConflictException("This message was deleted.");
        }
        if (Boolean.TRUE.equals(message.getIsImage())){
            throw new BadRequestException("A photo can't be edited.");
        }
        // The same rules as sending: no edits in a read-only conversation, by a banned sender or to someone hidden.
        authorize(principal.getId(), message.getConversation().getId());

        if (!content.equals(message.getContent())){
            message.setContent(content);
            message.setEditedAt(LocalDateTime.now());
            messageRepository.save(message);
            notificationRepository.updateMessageBody(message.getId(), NotificationTexts.clip(content));

            GetMessageDTO dto = messageMapper.toDTO(message);
            Map<String, Object> frame = new HashMap<>();
            frame.put("type", MessageChangeListener.UPDATED);
            frame.put("conversationId", dto.getConversationId());
            frame.put("message", dto);
            events.publishEvent(new MessageChangedEvent(dto.getConversationId(), frame));
            return dto;
        }
        return messageMapper.toDTO(message);
    }

    @Override
    @Transactional
    public void deleteMessage(CustomUserDetails principal, Long messageId){

        Message message = ownMessageForChange(principal.getId(), messageId);
        if (message.isDeleted()){
            return;
        }

        String photo = message.getImageUrl();
        message.setDeletedAt(LocalDateTime.now());
        message.setContent("");
        message.setImageUrl(null);
        messageRepository.save(message);
        if (photo != null){
            // Served to nobody from now on (no message names it), removed after commit. A chat photo report kept
            // its own copy (FileStorageService.copyAsEvidence), so the evidence is not affected.
            fileDeletionService.schedule(List.of(photo));
        }
        notificationRepository.updateMessageBody(message.getId(), DELETED_NOTICE);

        Long conversationId = message.getConversation().getId();
        // The deleted message itself (empty, deleted: true) travels with the frame, so a client replaces its copy.
        events.publishEvent(new MessageChangedEvent(conversationId, Map.of(
            "type", MessageChangeListener.DELETED,
            "conversationId", conversationId,
            "messageId", message.getId(),
            "message", messageMapper.toDTO(message))));
    }

    /**
     * V15: the message, locked, after the same lock order as every conversation write (the conversation row first)
     * and the membership check (404 for a stranger or across a block). Someone else's message: 403.
     */
    private Message ownMessageForChange(Long userId, Long messageId){

        Long conversationId = messageRepository.findConversationIdOf(messageId)
            .orElseThrow(() -> new ResourceNotFoundException("Message not found."));
        conversationRepository.findByIdForUpdate(conversationId);
        conversationService.getConversationForUser(conversationId, userId);

        Message message = messageRepository.findForChange(messageId)
            .orElseThrow(() -> new ResourceNotFoundException("Message not found."));
        if (!message.getSender().getId().equals(userId)){
            throw new AccessDeniedException("You can only change your own messages.");
        }
        return message;
    }

    /**
     * The rules for sending (as since Phase 9, now with their own refusal reasons): the sender is not banned; the
     * conversation exists, the sender is in it and there is no block (404 otherwise); the recipient is visible
     * (approved, not banned, not deleted, no block); and the two are still matched (otherwise read-only).
     */
    private Send authorize(Long senderId, Long conversationId){

        User sender = userRepository.findById(senderId).orElseThrow(() -> new UserNotFoundException(senderId));

        if (sender.isBanned()){
            throw new MessagingRefusedException(Reason.SENDER_BANNED);
        }

        // Lock order for every conversation write: the conversation row first (see ConversationRepository.findByIdForUpdate).
        conversationRepository.findByIdForUpdate(conversationId);
        Conversation conversation = conversationService.getConversationForUser(conversationId, senderId);

        User receiver = conversation.getUser1().getId().equals(senderId) ? conversation.getUser2() : conversation.getUser1();

        if (!memberVisibilityService.isVisible(receiver.getId(), senderId)){
            throw new MessagingRefusedException(Reason.RECIPIENT_UNAVAILABLE);
        }

        if (!matchService.isMatched(senderId, receiver.getId())){
            throw new MessagingRefusedException(Reason.NOT_MATCHED);
        }

        return new Send(sender, conversation, receiver);
    }

    private Message store(Send send, String content, boolean image, String imageUrl){

        Message message = new Message();
        message.setConversation(send.conversation());
        message.setSender(send.sender());
        message.setContent(content);
        message.setSentAt(LocalDateTime.now());
        message.setIsImage(image);
        message.setIsRead(false);
        message.setImageUrl(imageUrl);

        Message saved = messageRepository.save(message);

        Conversation conversation = send.conversation();
        conversation.setLastMessageAt(saved.getSentAt());
        // F8: the receiver now has something unread (cleared by ConversationService.markRead).
        if (conversation.getUser1().getId().equals(send.receiver().getId())){
            conversation.setUser1HasUnread(true);
        } else {
            conversation.setUser2HasUnread(true);
        }
        conversationRepository.save(conversation);

        // Phase 9 (root F5): the notification is written in this transaction (it commits or rolls back with the
        // message) and pushed after the commit, only when the receiver has no open chat connection.
        boolean receiverOnline = presenceRegistry.isOnline(send.receiver().getId());
        String preview = image ? "Sent a photo" : saved.getContent();
        notificationService.notify(send.receiver(), NotificationType.NEW_MESSAGE, saved.getId(),
            send.sender().getFirstName() + " " + send.sender().getLastName(), preview, !receiverOnline);

        return saved;
    }
}
