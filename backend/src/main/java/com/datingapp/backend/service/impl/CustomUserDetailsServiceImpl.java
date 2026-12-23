package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.Manager;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.CustomUserDetailsService;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsServiceImpl implements CustomUserDetailsService, UserDetailsService {

    private final  UserRepository userRepository;
    private final  ModeratorRepository moderatorRepository;
    private final  ManagerRepository managerRepository;

    /**
     * Resolves an e-mail in the order users, moderators, managers. Used only where nothing better is known
     * (login). Tokens never use it since Phase 5: they name their account, see {@link #loadAccount}.
     */
    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {

        return userRepository.findByEmail(email).filter(user -> !user.isDeleted()).map(CustomUserDetailsServiceImpl::of)
            .or(() -> moderatorRepository.findByEmail(email).map(CustomUserDetailsServiceImpl::of))
            .or(() -> managerRepository.findByEmail(email).map(CustomUserDetailsServiceImpl::of))
            .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }

    /** The account with this id in the table of this type, if it still exists. */
    @Override
    public Optional<CustomUserDetails> loadAccount(Role type, Long id){
        if(type == null || id == null){
            return Optional.empty();
        }
        return switch(type){
            case USER -> userRepository.findById(id).filter(user -> !user.isDeleted()).map(CustomUserDetailsServiceImpl::of); // a tombstone is no account (Phase 8)
            case MODERATOR -> moderatorRepository.findById(id).map(CustomUserDetailsServiceImpl::of);
            case MANAGER -> managerRepository.findById(id).map(CustomUserDetailsServiceImpl::of);
        };
    }

    // The role always follows the table, never the stored role column, so a row cannot claim another role.
    private static CustomUserDetails of(User u){
        return new CustomUserDetails(u.getId(), u.getEmail(), u.getPassword(), Role.USER, u.isBanned(), u.getTokenVersion());
    }

    private static CustomUserDetails of(Moderator m){
        return new CustomUserDetails(m.getId(), m.getEmail(), m.getPassword(), Role.MODERATOR, false, m.getTokenVersion());
    }

    private static CustomUserDetails of(Manager m){
        return new CustomUserDetails(m.getId(), m.getEmail(), m.getPassword(), Role.MANAGER, false, m.getTokenVersion());
    }
}
