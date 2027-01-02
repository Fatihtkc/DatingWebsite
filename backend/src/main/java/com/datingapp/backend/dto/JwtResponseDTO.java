package com.datingapp.backend.dto;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.datingapp.backend.enums.Role;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor 
public class JwtResponseDTO {
    private Long id;
    private String username;
    private String token;
    /** For SessionCookies only: the client gets it in an HttpOnly cookie. */
    @JsonIgnore
    private String refreshToken;
    private Role role;

    /** Only after a login that set up two-step verification: shown once. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<String> recoveryCodes;

    public JwtResponseDTO(Long id, String username, String token, String refreshToken, Role role){
        this(id, username, token, refreshToken, role, null);
    }
}
