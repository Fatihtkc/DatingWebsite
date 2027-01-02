package com.datingapp.backend.service;

import com.datingapp.backend.dto.PhotoReviewDTO.Reviewer;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.Manager;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** The names behind recorded staff decisions, one query per account table. A removed account has no name. */
@Component
@RequiredArgsConstructor
public class StaffNames {

    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;

    public record Key(Role type, Long id){}

    public Function<Key, Reviewer> load(Collection<Key> keys){
        Map<Key, String> names = new HashMap<>();
        List<Long> moderators = ids(keys, Role.MODERATOR);
        if (!moderators.isEmpty()){
            for (Moderator m : moderatorRepository.findAllById(moderators)){
                names.put(new Key(Role.MODERATOR, m.getId()), fullName(m.getFirstName(), m.getLastName()));
            }
        }
        List<Long> managers = ids(keys, Role.MANAGER);
        if (!managers.isEmpty()){
            for (Manager m : managerRepository.findAllById(managers)){
                names.put(new Key(Role.MANAGER, m.getId()), fullName(m.getFirstName(), m.getLastName()));
            }
        }
        return key -> new Reviewer(key.type(), key.id(), names.get(key));
    }

    private static List<Long> ids(Collection<Key> keys, Role type){
        return keys.stream().filter(key -> key.type() == type).map(Key::id).distinct().toList();
    }

    private static String fullName(String firstName, String lastName){
        String name = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
        return name.isEmpty() ? null : name;
    }
}
