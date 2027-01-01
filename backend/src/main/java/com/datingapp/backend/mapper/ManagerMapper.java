package com.datingapp.backend.mapper;

import com.datingapp.backend.dto.manager.ManagerCreateDTO;
import com.datingapp.backend.dto.manager.ManagerUpdateDTO;
import com.datingapp.backend.model.Manager;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ManagerMapper {

    public ManagerUpdateDTO toDTO(Manager manager){
        ManagerUpdateDTO dto = new ManagerUpdateDTO();

        dto.setId(manager.getId());
        dto.setFirstName(manager.getFirstName());
        dto.setLastName(manager.getLastName());
        dto.setEmail(manager.getEmail());
        dto.setStartDate(manager.getStartDate());
        dto.setPhone(manager.getPhone());
        // Only a stored upload is ever shown (S6, Phase 7); anything else, such as an old unrecognised URL, is null.
        dto.setImageUrl(com.datingapp.backend.media.MediaUrls.isStoredUpload(manager.getImageUrl()) ? manager.getImageUrl() : null);

        return dto;
    }

    public Manager toEntity(ManagerCreateDTO dto){

        Manager manager = new Manager();

        manager.setFirstName(dto.getFirstName());
        manager.setLastName(dto.getLastName());
        manager.setEmail(dto.getEmail());
        manager.setBirthDate(dto.getBirthDate());
        manager.setStartDate(dto.getStartDate());
        manager.setPhone(dto.getPhone());
        // imageUrl is never taken from the client (S6): it changes only through a photo upload in ManagerServiceImpl.

        return manager;
    }

    public void updateEntity(ManagerUpdateDTO dto, Manager manager){

        manager.setFirstName(dto.getFirstName());
        manager.setLastName(dto.getLastName());
        manager.setEmail(dto.getEmail());
        manager.setBirthDate(dto.getBirthDate());
        manager.setStartDate(dto.getStartDate());
        manager.setPhone(dto.getPhone());
        // imageUrl is never taken from the client (S6): it changes only through a photo upload in ManagerServiceImpl.
        
    }
}
