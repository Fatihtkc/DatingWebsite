package com.datingapp.backend.dto.user;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Body of DELETE /api/users/{id} (Phase 8): the current password confirms the deletion. */
@Data
@NoArgsConstructor
public class DeleteAccountRequestDTO {

    @NotBlank(message = "Enter your password to delete your account.")
    private String password;
}
