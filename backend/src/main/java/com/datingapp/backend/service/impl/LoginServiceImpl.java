package com.datingapp.backend.service.impl;

import com.datingapp.backend.monitoring.AppMetrics;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.LoginRequestDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.TooManyLoginAttemptsException;
import com.datingapp.backend.model.Manager;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.security.PasswordUtil;
import com.datingapp.backend.service.LoginAttemptService;
import com.datingapp.backend.service.LoginService;
import com.datingapp.backend.service.RefreshTokenService;

import lombok.RequiredArgsConstructor;

import java.util.Optional;

import com.datingapp.backend.exception.AccountBannedException;
import com.datingapp.backend.security.EmailNormalizer;
import java.util.UUID;
import com.datingapp.backend.exception.InvalidCredentialsException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LoginServiceImpl implements LoginService {

    private final UserRepository userRepository;
    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;
    private final PasswordUtil passwordUtil;
    private final LoginAttemptService loginAttemptService;
    private final RefreshTokenService refreshTokenService;
    private final JwtUtil jwtUtil;

    private record LoginUser(Long id, String username, String email, String password, Role role, boolean banned, int tokenVersion){}

    private volatile String dummyHash;

    @Override
    public JwtResponseDTO login(LoginRequestDTO loginRequest, String ip){

        // Normalised once: the lookup, the lockout key and the tokens all use the same form (Phase 6b).
        String email = EmailNormalizer.normalize(loginRequest.getEmail());

        if(loginAttemptService.isLocked(email, ip)){
            AppMetrics.login("locked");
            throw new TooManyLoginAttemptsException("Too many failed attempts. Please try again later.");
        }

        Optional<LoginUser> found = findLoginUser(email);

        // S9: the same work and the same bookkeeping whether or not the account exists. An unknown e-mail is
        // checked against a dummy BCrypt hash of the same cost, and its failure is recorded, so neither the
        // response time nor the lockout (429 after 5 failures) tells whether the address has an account.
        String hash = found.map(LoginUser::password).orElseGet(this::dummyHash);
        boolean passwordMatches = passwordUtil.checkPassword(loginRequest.getPassword(), hash);

        if(found.isEmpty() || !passwordMatches){

            loginAttemptService.recordAttempt(email, ip, false);

            AppMetrics.login("bad_credentials");
            throw new InvalidCredentialsException();
        }

        LoginUser loginUser = found.get();

        if(loginUser.banned()){
            AppMetrics.login("banned");
            throw new AccountBannedException();
        }

        loginAttemptService.recordAttempt(email, ip, true);
        AppMetrics.login("success");

        CustomUserDetails userDetails = new CustomUserDetails(loginUser.id(), loginUser.email(), loginUser.password(), loginUser.role(), loginUser.banned(), loginUser.tokenVersion());

        String jwt = jwtUtil.generateJwtToken(userDetails);
        String refreshToken = refreshTokenService.create(userDetails);

        return new JwtResponseDTO(loginUser.id(), loginUser.username(), jwt, refreshToken, loginUser.role());
    }

    /**
     * A BCrypt hash of a random secret, made once with the same encoder (and cost) as real passwords. Nothing can
     * match it; checking against it only costs the same time as checking a real password.
     */
    private String dummyHash(){
        String hash = dummyHash;
        if(hash == null){
            hash = passwordUtil.encodePassword(UUID.randomUUID().toString());
            dummyHash = hash;
        }
        return hash;
    }

    private Optional<LoginUser> findLoginUser(String email){

        // The stored e-mail (not the typed one) goes into the tokens: token checks compare it exactly.
        return userRepository.findByEmail(email)
                .map(user -> new LoginUser(user.getId(), user.getUsername(), user.getEmail(), user.getPassword(), Role.USER, user.isBanned(), user.getTokenVersion()))
                .or(() -> moderatorRepository.findByEmail(email)
                        .map(m -> new LoginUser(m.getId(), m.getEmail(), m.getEmail(), m.getPassword(), Role.MODERATOR, false, m.getTokenVersion())))
                .or(() -> managerRepository.findByEmail(email)
                        .map(m -> new LoginUser(m.getId(), m.getEmail(), m.getEmail(), m.getPassword(), Role.MANAGER, false, m.getTokenVersion())));
    }

    @Override
    public Optional<User> findUserByEmail(String email){
        return userRepository.findByEmail(email);
    }
    
    @Override
    public Optional<Moderator> findModeratorByEmail(String email){
        return moderatorRepository.findByEmail(email);
    }
    
    @Override
    public Optional<Manager> findManagerByEmail(String email){
        return managerRepository.findByEmail(email);
    }

    @Override
    public boolean validatePassword(String rawPassword, String storedPassword){
        return passwordUtil.checkPassword(rawPassword, storedPassword);
    }

}
