package com.datingapp.backend.security;

import com.datingapp.backend.service.CustomUserDetailsService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Turns an access token into the account it was issued for, or nothing. Shared by the HTTP filter and the
 * STOMP CONNECT check so both apply the same rules (Phase 5):
 * <ol>
 *   <li>the token is valid and names its account (table and id);</li>
 *   <li>that account still exists, loaded from <em>its own</em> table, never by e-mail lookup order;</li>
 *   <li>its e-mail still equals the token subject (an e-mail change ends old tokens);</li>
 *   <li>its token_version equals the token's (password change or reset, ban: all old tokens end);</li>
 *   <li>it is not banned.</li>
 * </ol>
 */
@Component
@RequiredArgsConstructor
public class AccessTokenAuthenticator {

    private final JwtUtil jwtUtil;
    private final CustomUserDetailsService accounts;

    public Optional<CustomUserDetails> authenticate(String token){
        if(token == null || token.isBlank()){
            return Optional.empty();
        }
        return jwtUtil.parseAccessToken(token).flatMap(claims ->
            accounts.loadAccount(claims.accountType(), claims.accountId())
                .filter(account -> account.getEmail() != null && account.getEmail().equals(claims.email()))
                .filter(account -> account.getTokenVersion() == claims.tokenVersion())
                .filter(CustomUserDetails::isAccountNonLocked));
    }

    /**
     * True while the account a long-lived session (a chat WebSocket) was opened for would still accept the token it
     * was opened with: it exists (not deleted), has the same e-mail and token version, and is not banned. A password
     * change or reset, a ban or an e-mail change ends such a session like every access token (audit 2026-12-22).
     */
    public boolean isStillValid(CustomUserDetails session){
        if(session == null || session.getRole() == null || session.getId() == null){
            return false;
        }
        return accounts.loadAccount(session.getRole(), session.getId())
            .filter(account -> account.getEmail() != null && account.getEmail().equals(session.getEmail()))
            .filter(account -> account.getTokenVersion() == session.getTokenVersion())
            .filter(CustomUserDetails::isAccountNonLocked)
            .isPresent();
    }
}
