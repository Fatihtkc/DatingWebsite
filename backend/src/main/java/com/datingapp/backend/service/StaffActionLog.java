package com.datingapp.backend.service;

import com.datingapp.backend.dto.StaffActionDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.enums.StaffActionType;
import com.datingapp.backend.model.StaffAction;
import com.datingapp.backend.repository.StaffActionRepository;
import com.datingapp.backend.security.CustomUserDetails;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** What managers did to accounts. The actor is the manager signed in to the current request. */
@Component
@RequiredArgsConstructor
public class StaffActionLog {

    private final StaffActionRepository repository;
    private final StaffNames staffNames;
    private final Clock clock;

    /** Commits or rolls back with the change it records. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(StaffActionType action, Role targetType, Long targetId){
        StaffAction entry = new StaffAction();
        entry.setAction(action);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        entry.setTargetName(name(targetType, targetId));
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller != null && caller.getPrincipal() instanceof CustomUserDetails manager && manager.getRole() == Role.MANAGER){
            entry.setActorId(manager.getId());
            entry.setActorName(name(Role.MANAGER, manager.getId()));
        }
        entry.setDoneAt(LocalDateTime.now(clock));
        repository.save(entry);
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public Page<StaffActionDTO> history(Pageable pageable){
        return repository.findAllByOrderByIdDesc(PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())).map(StaffActionDTO::of);
    }

    private String name(Role type, Long id){
        StaffNames.Key key = new StaffNames.Key(type, id);
        return staffNames.load(List.of(key)).apply(key).name();
    }
}
