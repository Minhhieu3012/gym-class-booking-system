package com.gym.gym_booking.dto.feedback;

import com.gym.gym_booking.entity.Feedback;

import java.time.LocalDateTime;

public record FeedbackResponseDTO(
        Long id,
        Long memberId,
        String category,
        String subject,
        String description,
        String attachmentUrl,
        Feedback.Status status,
        String adminNote,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {}
