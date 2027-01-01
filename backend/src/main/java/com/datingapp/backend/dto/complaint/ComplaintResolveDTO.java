package com.datingapp.backend.dto.complaint;

import jakarta.validation.constraints.Size;

import lombok.Data;
import lombok.NoArgsConstructor;

/** PUT /api/complaints/{id}/resolve (F11): an optional note for the other staff, never shown to members. */
@Data
@NoArgsConstructor
public class ComplaintResolveDTO {

    @Size(max = 1000)
    private String note;
}
