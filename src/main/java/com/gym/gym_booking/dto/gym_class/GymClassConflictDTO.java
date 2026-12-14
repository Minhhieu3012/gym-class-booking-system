package com.gym.gym_booking.dto.gym_class;

import com.fasterxml.jackson.annotation.JsonInclude;

public record GymClassConflictDTO(
        String type,
        Long roomId,
        String roomName,
        Long trainerId,
        String trainerName,
        Long firstClassId,
        Long secondClassId,
        String conflictTime,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long trainerTimeSlotId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long ptBookingId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long secondPtBookingId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long memberId,
        @JsonInclude(JsonInclude.Include.NON_NULL) String memberName
) {
    public GymClassConflictDTO(
            String type,
            Long roomId,
            String roomName,
            Long trainerId,
            String trainerName,
            Long firstClassId,
            Long secondClassId,
            String conflictTime
    ) {
        this(type, roomId, roomName, trainerId, trainerName, firstClassId, secondClassId, conflictTime,
                null, null, null, null, null);
    }
}
