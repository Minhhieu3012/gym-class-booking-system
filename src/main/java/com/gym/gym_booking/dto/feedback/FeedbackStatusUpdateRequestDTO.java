package com.gym.gym_booking.dto.feedback;

import com.gym.gym_booking.entity.Feedback;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FeedbackStatusUpdateRequestDTO(
        @NotNull Feedback.Status status,
        @Size(max = 5000) String adminNote
) {}
