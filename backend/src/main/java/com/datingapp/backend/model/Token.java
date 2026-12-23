package com.datingapp.backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Token {

    public enum TokenType {PASSWORD_RESET}

    @Id
    private String hashToken;

    /** The member, for a member's token (keeps V2's ON DELETE CASCADE); null for a staff account's token (V11). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    /** V11 (F12): which account the token resets: its table and the id in it (ids repeat across the tables). */
    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private com.datingapp.backend.enums.Role accountType;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Enumerated(EnumType.STRING)
    private TokenType type;

    private LocalDateTime expiryDate;

    public void setExpiryDate(LocalDateTime expiryDate) {
        if (expiryDate == null) {
            throw new IllegalArgumentException("The expiration date cannot be null.");
        }
        this.expiryDate = expiryDate;
    }
    
    public LocalDateTime getExpiryDate() {
        return this.expiryDate;
    }

}
