package com.gym.gym_booking.dto.feedback;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FeedbackSubmitRequestDTO(
        @NotBlank @Size(max = 100) String category,
        @NotBlank @Size(max = 200) String subject,
        @NotBlank @Size(max = 5000) String description,
        @Size(max = 2048) String attachmentUrl
) {}
