package com.datingapp.backend.service.impl;

import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.MemberVisibilityService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MemberVisibilityServiceImpl implements MemberVisibilityService {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public boolean isVisible(Long targetId, Long viewerId){
        return find(targetId, viewerId).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public User requireVisible(Long targetId, Long viewerId){
        return find(targetId, viewerId).orElseThrow(() -> new UserNotFoundException("User not found with id: " + targetId));
    }

    private Optional<User> find(Long targetId, Long viewerId){
        if(targetId == null || viewerId == null){
            return Optional.empty();
        }
        if(Objects.equals(targetId, viewerId)){
            return userRepository.findById(targetId);
        }
        return userRepository.findVisibleToMember(targetId, viewerId);
    }
}
