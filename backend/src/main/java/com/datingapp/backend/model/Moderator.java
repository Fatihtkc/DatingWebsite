package com.datingapp.backend.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.AllArgsConstructor;
import java.time.LocalDate;
import com.datingapp.backend.enums.Role;
import com.fasterxml.jackson.annotation.JsonIgnore;


@Entity
@Table(name = "moderators")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Moderator {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    private String firstName;
    private String lastName;

    private String imageUrl;

    @Column(nullable = false, unique = true)
    @Email(message = "Geçerli bir email giriniz")
    private String email;
    
    private LocalDate birthDate;
    
    private LocalDate startDate;

    @Column(nullable = false, unique = true)
    private String phone;
    
    @JsonIgnore
    private String password;

    @Enumerated(EnumType.STRING)
    private Role role=Role.MODERATOR;

    /**
     * Bumped whenever every access token of this account must stop working at once (password change or reset,
     * ban, e-mail change). Access tokens carry the value they were issued with (claim "ver").
     */
    @Column(name = "token_version", nullable = false)
    private int tokenVersion = 0;

    public void incrementTokenVersion(){
        tokenVersion++;
    }
}
