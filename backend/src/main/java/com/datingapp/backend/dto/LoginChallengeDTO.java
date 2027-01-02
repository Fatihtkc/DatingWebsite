package com.datingapp.backend.dto;

import com.datingapp.backend.enums.LoginStep;

/** The password was right; the login continues at POST /api/auth/login/verify with this challenge and a code. */
public record LoginChallengeDTO(String challenge, LoginStep step){}
