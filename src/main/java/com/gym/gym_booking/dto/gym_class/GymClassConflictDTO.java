package com.gym.gym_booking.dto.gym_class;

public record GymClassConflictDTO(String type, Long roomId, String roomName, Long trainerId,
        String trainerName, Long firstClassId, Long secondClassId, String conflictTime) {}
