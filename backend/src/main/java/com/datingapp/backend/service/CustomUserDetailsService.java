package com.datingapp.backend.service;

import org.springframework.security.core.userdetails.*;

public interface CustomUserDetailsService{
    UserDetails loadUserByUsername(String email);

    /** The account with this id in the table of this type (Phase 5: tokens resolve their account this way). */
    java.util.Optional<com.datingapp.backend.security.CustomUserDetails> loadAccount(com.datingapp.backend.enums.Role type, Long id);
}
