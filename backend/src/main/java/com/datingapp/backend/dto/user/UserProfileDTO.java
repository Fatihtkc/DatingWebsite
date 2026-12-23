package com.datingapp.backend.dto.user;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * The full profile, for its owner (GET /api/users/profile, PUT /api/users/profile/{id}) and for staff. Adds
 * the date of birth to {@link PublicProfileDTO}: the edit page resends it because the update overwrites
 * every field. Never return this type to another member.
 */
@Getter
@Setter
@NoArgsConstructor
public class UserProfileDTO extends PublicProfileDTO {

    private LocalDate birthDate;

    /** True for a deleted account (Phase 8): staff then see a tombstone with no personal data. */
    private boolean deleted;
}
