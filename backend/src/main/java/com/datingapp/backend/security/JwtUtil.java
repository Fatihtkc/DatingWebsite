package com.datingapp.backend.security;

import com.datingapp.backend.enums.Role;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;

import java.time.Duration;
import java.util.Base64;

/**
 * HS512 access tokens. The subject stays the account's e-mail (the architecture notes, section 13). Since Phase 5 a
 * token also names its account and the token version it was issued with:
 * <ul>
 *   <li>{@code typ}: the account table, USER, MODERATOR or MANAGER;</li>
 *   <li>{@code aid}: the id in that table;</li>
 *   <li>{@code ver}: the account's token_version at issue time.</li>
 * </ul>
 * A token without these claims (issued before Phase 5) is refused.
 */
@Component
public class JwtUtil{

    static final String CLAIM_ACCOUNT_TYPE = "typ";
    static final String CLAIM_ACCOUNT_ID = "aid";
    static final String CLAIM_TOKEN_VERSION = "ver";

    /** What a valid access token says about its account. */
    public record AccessTokenClaims(String email, Role accountType, long accountId, int tokenVersion){}

    @Value("${jwt.access-token-ttl}")
    private Duration accessTokenTtl;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private SecretKey getSigningKey(){
        byte[] keyBytes = Base64.getDecoder().decode(jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateJwtToken(CustomUserDetails account){

        return Jwts.builder()
                .subject(account.getUsername())
                .claim(CLAIM_ACCOUNT_TYPE, account.getRole().name())
                .claim(CLAIM_ACCOUNT_ID, account.getId())
                .claim(CLAIM_TOKEN_VERSION, account.getTokenVersion())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + accessTokenTtl.toMillis()))
                .signWith(getSigningKey(), Jwts.SIG.HS512)
                .compact();
    }

    /**
     * The claims of a correctly signed, unexpired token that names its account; empty for anything else
     * (bad signature, expired, malformed, or issued before Phase 5 without the account claims).
     */
    public Optional<AccessTokenClaims> parseAccessToken(String token){
        try{
            // jjwt 0.13 (Phase 10): parseSignedClaims accepts only a signed token whose signature verifies with our key;
            // unsigned (alg=none) and otherwise-signed tokens throw.
            Claims claims = Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token).getPayload();

            String email = claims.getSubject();
            String type = claims.get(CLAIM_ACCOUNT_TYPE, String.class);
            Number id = claims.get(CLAIM_ACCOUNT_ID, Number.class);
            Number version = claims.get(CLAIM_TOKEN_VERSION, Number.class);

            if(email == null || type == null || id == null || version == null){
                return Optional.empty();
            }
            return Optional.of(new AccessTokenClaims(email, Role.valueOf(type), id.longValue(), version.intValue()));

        } catch(JwtException | IllegalArgumentException e){
            return Optional.empty();
        }
    }
}
