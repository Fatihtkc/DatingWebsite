package com.datingapp.backend.dto.complaint;

import com.datingapp.backend.enums.ComplaintResolution;

import jakarta.validation.constraints.NotNull;

/** PUT /api/complaints/{id}/resolve: the outcome, seen by staff only. */
public record ComplaintResolveDTO(@NotNull(message = "Choose an outcome.") ComplaintResolution resolution){
}
