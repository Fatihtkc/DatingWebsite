package com.datingapp.backend.dto;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.enums.StaffActionType;
import com.datingapp.backend.model.StaffAction;

import java.time.LocalDateTime;

/** One entry of the staff action history; {@code actorId} is null when the server did it. */
public record StaffActionDTO(Long id, StaffActionType action, Role targetType, Long targetId, String targetName, Long actorId, String actorName,
                             LocalDateTime doneAt) {

    public static StaffActionDTO of(StaffAction a){
        return new StaffActionDTO(a.getId(), a.getAction(), a.getTargetType(), a.getTargetId(), a.getTargetName(), a.getActorId(), a.getActorName(), a.getDoneAt());
    }
}
