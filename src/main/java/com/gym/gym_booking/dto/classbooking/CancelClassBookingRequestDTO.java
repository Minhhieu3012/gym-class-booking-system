package com.gym.gym_booking.dto.classbooking;

import jakarta.validation.constraints.Size;

public record CancelClassBookingRequestDTO(@Size(max = 1000) String cancelReason) {}
