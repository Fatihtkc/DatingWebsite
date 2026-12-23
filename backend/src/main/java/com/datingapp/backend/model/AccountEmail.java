package com.datingapp.backend.model;

import com.datingapp.backend.enums.Role;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

/**
 * One row per account across users, moderators and managers (Phase 6b, root issue S3). The primary key is the
 * normalised e-mail, so the database itself refuses a second account with the same address, also when two
 * are created at the same moment in different tables. Written in the same transaction as the account:
 * creation, e-mail change and deletion (AccountEmailService).
 */
@Entity
@Table(name = "account_emails",
    uniqueConstraints = @UniqueConstraint(name = "uk_account_emails_account", columnNames = {"account_type", "account_id"}))
@Getter
@Setter
@NoArgsConstructor
public class AccountEmail implements Persistable<String> {

    /**
     * New rows must be INSERTed, never merged: with an assigned id Spring Data would otherwise merge, and a merge
     * onto an existing address would silently UPDATE it to another account instead of failing.
     */
    @Transient
    private boolean newRow = true;

    @Override
    public String getId(){
        return email;
    }

    @Override
    public boolean isNew(){
        return newRow;
    }

    @PostLoad
    @PostPersist
    void markNotNew(){
        newRow = false;
    }

    /** Normalised (EmailNormalizer); compared byte for byte (utf8mb4_bin). */
    @Id
    @Column(name = "email", nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private Role accountType;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    public AccountEmail(String email, Role accountType, Long accountId){
        this.email = email;
        this.accountType = accountType;
        this.accountId = accountId;
    }
}
