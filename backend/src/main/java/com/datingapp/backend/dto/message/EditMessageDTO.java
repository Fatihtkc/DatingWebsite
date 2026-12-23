package com.datingapp.backend.dto.message;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** PUT /api/messages/{messageId} (V15): the new text, with the same rules as a sent message. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EditMessageDTO {

    @NotBlank
    @Size(max = 2000)
    private String content;
}
