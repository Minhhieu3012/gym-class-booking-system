package com.gym.gym_booking.dto.class_booking;

import jakarta.validation.constraints.Size;

public record CancelClassBookingRequestDTO(@Size(max = 1000) String cancelReason) {}
