package com.datingapp.backend.dto.user;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Body of PUT /api/users/me/location: the caller's own position, the only way to change it after signup.
 * The server stores it rounded to 3 decimal places (about 110 m) and never returns it.
 */
@Data
@NoArgsConstructor
public class LocationUpdateDTO {

    @NotNull
    @DecimalMin("-90.0")
    @DecimalMax("90.0")
    private Double latitude;

    @NotNull
    @DecimalMin("-180.0")
    @DecimalMax("180.0")
    private Double longitude;
}
