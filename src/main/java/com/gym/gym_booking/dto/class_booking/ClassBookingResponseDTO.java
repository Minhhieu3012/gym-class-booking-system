package com.gym.gym_booking.dto.class_booking;

import com.gym.gym_booking.enums.AttendanceStatus;
import com.gym.gym_booking.enums.ClassBookingStatus;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class ClassBookingResponseDTO {

    private Long id;

    private LocalDateTime bookedAt;

    private LocalDateTime cancelledAt;

    private String cancellationReason;

    private AttendanceStatus attendanceStatus;

    private ClassBookingStatus status;

    private Long memberId;

    private String memberName;

    private Long memberPackageId;

    private Long gymClassId;

    private String gymClassTitle;

    private String classTypeName;

    private Long trainerId;

    private String trainerName;

    private Long roomId;

    private String roomName;

    private LocalDateTime startTime;

    private LocalDateTime endTime;
}