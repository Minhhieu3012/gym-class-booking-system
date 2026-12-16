package com.gym.gym_booking.dto.progressnote;

import jakarta.validation.constraints.NotBlank;

public record UpdateProgressNoteRequestDTO(@NotBlank(message = "content cannot be blank") String content) {}
