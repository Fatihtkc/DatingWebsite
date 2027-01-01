package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.stats.UserStatsDTO;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.UserStatsService;

import java.time.Clock;
import java.time.LocalDate;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserStatsServiceImpl implements UserStatsService {

    private final UserRepository userRepository;
    private final Clock clock;

    /** Members only, deleted accounts left out; the average age is in completed years on today's date (F12). */
    @Override
    @Transactional(readOnly = true)
    public UserStatsDTO getStats(){
        return new UserStatsDTO(
            userRepository.countAllUsers(),
            userRepository.averageAgeOn(LocalDate.now(clock)),
            userRepository.genderDistribution(),
            userRepository.relationshipTypes()
        );
    }
}
