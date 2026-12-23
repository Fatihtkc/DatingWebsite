package com.datingapp.backend.mapper;

import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.model.Message;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MessageMapper {
    
    public GetMessageDTO toDTO(Message message){
        GetMessageDTO dto = new GetMessageDTO();
        dto.setId(message.getId());
        dto.setConversationId(message.getConversation().getId());
        dto.setSenderId(message.getSender().getId());
        dto.setSentAt(message.getSentAt());
        dto.setIsRead(message.getIsRead());
        dto.setEditedAt(message.getEditedAt());
        // V15: a deleted message carries nothing of what it said or showed.
        dto.setDeleted(message.isDeleted());
        dto.setContent(message.isDeleted() ? "" : message.getContent());
        dto.setIsImage(!message.isDeleted() && Boolean.TRUE.equals(message.getIsImage()));
        return dto;
    }

}
