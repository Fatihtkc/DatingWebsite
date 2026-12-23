package com.datingapp.backend.dto.notification;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * GET and PUT /api/notifications/settings. Phase 9: PUT replaces all three switches, so every one is required
 * (a missing one is 400 VALIDATION_FAILED instead of silently becoming false). JSON names are unchanged.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationSettingsDTO {

    @NotNull(message = "Choose whether match notifications are on.")
    private Boolean matchNotificationsEnabled;

    @NotNull(message = "Choose whether message notifications are on.")
    private Boolean messageNotificationsEnabled;

    @NotNull(message = "Choose whether like notifications are on.")
    private Boolean likeNotificationsEnabled;
}
