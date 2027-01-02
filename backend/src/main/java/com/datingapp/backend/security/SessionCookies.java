package com.datingapp.backend.security;

import com.datingapp.backend.dto.JwtResponseDTO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * The refresh token travels only in this cookie, never in a response body: HttpOnly, so no script on the page can read
 * it; SameSite=Strict, so another site cannot make the browser send it; and only to /api/auth. A request from another
 * origin of the same site is refused by the CORS filter, which checks Origin on every request that carries one.
 */
@Component
public class SessionCookies {

    public static final String REFRESH = "soulm_refresh";

    /** A random value kept after logout. It opens nothing: it only tells a browser that logged in before from a stranger's. */
    public static final String DEVICE = "soulm_device";
    public static final Duration DEVICE_TTL = Duration.ofDays(180);

    private static final String PATH = "/api/auth";

    private final boolean secure;
    private final Duration refreshTtl;

    public SessionCookies(@Value("${app.require-ssl:false}") boolean secure, @Value("${jwt.refresh-token-ttl}") Duration refreshTtl){
        this.secure = secure;
        this.refreshTtl = refreshTtl;
    }

    /** 200 with the session in the body and its refresh token in the cookie. */
    public ResponseEntity<JwtResponseDTO> signedIn(JwtResponseDTO session){
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, cookie(REFRESH, session.getRefreshToken(), refreshTtl))
            .body(session);
    }

    /** The same after a login, which also makes this browser a known one (KnownDeviceService). */
    public ResponseEntity<JwtResponseDTO> signedIn(JwtResponseDTO session, String deviceToken){
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, cookie(REFRESH, session.getRefreshToken(), refreshTtl), cookie(DEVICE, deviceToken, DEVICE_TTL))
            .body(session);
    }

    /** The Set-Cookie value that removes the refresh token from the browser. */
    public String cleared(){
        return cookie(REFRESH, "", Duration.ZERO);
    }

    private String cookie(String name, String value, Duration maxAge){
        return ResponseCookie.from(name, value).httpOnly(true).secure(secure).sameSite("Strict").path(PATH).maxAge(maxAge).build().toString();
    }
}
