package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor 
public class FcmTokenUpdateDTO{

    /** FCM registration token (V12 stores up to 1024 characters; the old column held 255). */
    @NotBlank
    @Size(max = 1024)
    private String token;

    /** V13: the code this browser received by push (POST .../fcm-token/challenge); needed unless the token is already this member's. */
    @Size(max = 128)
    private String proof;
}