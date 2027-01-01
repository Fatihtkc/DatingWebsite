package com.datingapp.backend.dto.moderator;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Phase 9 (root F9): PUT is a full update. First name, last name, e-mail and phone are required; the dates are
 * written as sent (null clears them). The image is changed only through the multipart part, never from here.
 */
@Data
@NoArgsConstructor
public class ModeratorUpdateDTO {

    /** Returned in responses; ignored in a PUT body (the path id decides, Phase 9). */
    private Long id;
    
    @NotBlank(message = "Name cannot be blank")
    @Size(min = 2, max = 50, message = "Name must be between 2 and 50 characters")
    private String firstName;

    @NotBlank(message = "Last name cannot be blank")
    @Size(min = 2, max = 50, message = "Last name must be between 2 and 50 characters")
    private String lastName;

    @NotBlank(message = "Email cannot be left blank")
    @Email(message = "Please enter a valid email address")
    @Size(max = 254)
    private String email;

    @Past(message = "Date of birth must be a past date")
    private LocalDate birthDate;

    @PastOrPresent(message = "The start date cannot be a future date")
    private LocalDate startDate;

    @NotBlank(message = "Phone number cannot be left blank")
    @Pattern(regexp = "^\\+?[0-9]{10,15}$", message = "Enter a valid phone number")
    private String phone;

    @Size(max = 500, message = "Image URL can be at most 500 characters long")
    private String imageUrl;
}
