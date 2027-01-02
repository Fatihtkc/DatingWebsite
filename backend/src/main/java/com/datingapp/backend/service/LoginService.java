package com.datingapp.backend.service;

import com.datingapp.backend.dto.BanAppealRequestDTO;
import com.datingapp.backend.dto.TwoFactorSetupDTO;
import com.datingapp.backend.records.LoginResult;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.dto.LoginRequestDTO;
import com.datingapp.backend.model.Manager;

import java.util.Optional;

public interface LoginService {


    Optional<User> findUserByEmail(String email);
    
    Optional<Moderator> findModeratorByEmail(String email);
    
    Optional<Manager> findManagerByEmail(String email);

    boolean validatePassword(String rawPassword, String storedPassword);

    /** {@code deviceToken}: the browser's known-device cookie, or null. */
    LoginResult login(LoginRequestDTO loginRequest, String ip, String deviceToken);

    /** A banned member asks to have the ban looked at again; checked like a login, lockout included. */
    void appealBan(BanAppealRequestDTO request, String ip, String deviceToken);

    /** The authenticator key for a login that is at TOTP_SETUP. */
    TwoFactorSetupDTO beginSetup(String challenge);

    LoginResult verify(String challenge, String code, String deviceToken);
}
