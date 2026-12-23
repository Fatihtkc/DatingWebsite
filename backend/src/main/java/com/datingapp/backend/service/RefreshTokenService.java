package com.datingapp.backend.service;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;

public interface RefreshTokenService {

    /** Issues a new refresh token (a new family) bound to this account: its table, id and e-mail. */
    String create(CustomUserDetails account);
    AuthTokens refresh(String rawRefreshToken);
    void revoke(String rawRefreshToken);
    /** Revokes every refresh token of exactly this account (by table and id, not by e-mail). */
    void revokeAllForAccount(Role accountType, Long accountId);

    record AuthTokens(Long id, String username, String accessToken, String refreshToken, Role role){}
}
