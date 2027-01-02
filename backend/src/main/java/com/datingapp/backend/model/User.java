package com.datingapp.backend.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.AllArgsConstructor;
import java.time.LocalDate;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import com.datingapp.backend.enums.Alcohol;
import com.datingapp.backend.enums.BodyType;
import com.datingapp.backend.enums.Diet;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.enums.Smoking;
import com.fasterxml.jackson.annotation.JsonIgnore;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    //Authentication
    @Column(nullable = false, length = 50, unique = true)
    private String username;

    @Column(nullable = false, unique = true)
    @Email(message = "Geçerli bir email giriniz")
    private String email;
    
    @Column(nullable = false)
    @JsonIgnore
    private String password;

    //Personal Information
    @Column(length = 100)
    private String firstName;

    @Column(length = 100)
    private String lastName;

    @Column(nullable = false) // every member has one since V4 (Phase 6a)
    private LocalDate birthDate;
    
    @Enumerated(EnumType.STRING)
    private Gender gender;

    private Double height;

    @Enumerated(EnumType.STRING)
    private BodyType bodyType;

    @Enumerated(EnumType.STRING)
    private Diet diet;

    @Column(length = 1000) // V4 (A9)
    private String hobbies;

    private String favoriteMusic;

    @Column(length = 500) // V4 (A9)
    private String weekendPlans;

    @Column(length = 500) // V4 (A9)
    private String location;

    @Lob
    private String shorterBio;
    
    //Preferences
    @Column(name = "relationship_type")
    @Enumerated(EnumType.STRING)
    private RelationshipType relationshipType;

    
    //Habits
    @Enumerated(EnumType.STRING)
    private Smoking smoke;

    @Enumerated(EnumType.STRING)
    private Alcohol alcohol;

    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "location_point", columnDefinition = "POINT SRID 4326",  nullable = false)
    private Point locationPoint;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<UserImage> images;

    //Moderation
    @Column(nullable = false)
    private boolean approved = false;

    @Column(nullable = false)
    private boolean banned = false;

    /** V17: why the account is banned now. */
    @Enumerated(EnumType.STRING)
    @Column(name = "ban_reason")
    private com.datingapp.backend.enums.BanReason banReason;

    /** V20: when the member signed up; null for accounts from before. */
    private java.time.LocalDateTime createdAt;

    /** V18: when a moderator last approved the account; new members are shown more for a while. */
    private java.time.LocalDateTime approvedAt;

    /** V19: when a moderator confirmed that the photos show this person; null without the badge. */
    private java.time.LocalDateTime verifiedAt;

    /** V22: of e-mails and push messages; follows the browser at every login and session renewal. */
    @Column(nullable = false, length = 2)
    private String language = "en";

    /** V18: when the member last signed in or renewed a session. Staff and members never see it. */
    private java.time.LocalDateTime lastActiveAt;

    @Enumerated(EnumType.STRING)
    private Role role = Role.USER;

    /**
     * Bumped whenever every access token of this account must stop working at once (password change or reset,
     * ban, e-mail change). Access tokens carry the value they were issued with (claim "ver").
     */
    @Column(name = "token_version", nullable = false)
    private int tokenVersion = 0;

    /**
     * Set when the member deleted their account (Phase 8). The row is then a tombstone: no personal data, no
     * sessions, excluded from every member and staff list, kept so complaints keep their account.
     */
    @Column(name = "deleted_at")
    private java.time.LocalDateTime deletedAt;

    public boolean isDeleted(){
        return deletedAt != null;
    }

    public void incrementTokenVersion(){
        tokenVersion++;
    }
}
