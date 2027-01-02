package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** PUT /api/users/me/images/order: every own photo once, the main photo first. */
public record PhotoOrderDTO(@NotEmpty @Size(max = 100) List<@NotNull Long> imageIds){
}
