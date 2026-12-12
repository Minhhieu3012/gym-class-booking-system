package com.gym.gym_booking.dto.gym_class;

import jakarta.validation.constraints.Size;

public record CancelGymClassRequestDTO(@Size(max = 1000) String reason) {}
