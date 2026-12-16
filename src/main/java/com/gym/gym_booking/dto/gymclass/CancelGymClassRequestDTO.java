package com.gym.gym_booking.dto.gymclass;

import jakarta.validation.constraints.Size;

public record CancelGymClassRequestDTO(@Size(max = 1000) String reason) {}
