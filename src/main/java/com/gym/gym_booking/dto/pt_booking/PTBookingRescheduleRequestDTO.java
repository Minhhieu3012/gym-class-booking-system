package com.gym.gym_booking.dto.pt_booking;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PTBookingRescheduleRequestDTO {

    @NotNull(message = "New time slot ID is required")
    @JsonAlias({"newTrainerTimeSlotId", "timeSlotId", "trainerTimeSlotId"})
    private Long newTimeSlotId;
}
