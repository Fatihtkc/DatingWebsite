package com.datingapp.backend.records;

import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.LoginChallengeDTO;

/** Either a session (with the value of the known-device cookie) or the next step of the login. */
public record LoginResult(JwtResponseDTO session, String deviceToken, LoginChallengeDTO challenge){

    public static LoginResult signedIn(JwtResponseDTO session, String deviceToken){
        return new LoginResult(session, deviceToken, null);
    }

    public static LoginResult next(LoginChallengeDTO challenge){
        return new LoginResult(null, null, challenge);
    }
}
