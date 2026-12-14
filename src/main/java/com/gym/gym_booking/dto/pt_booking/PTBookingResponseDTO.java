package com.gym.gym_booking.dto.pt_booking;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.gym.gym_booking.enums.AttendanceStatus;
import com.gym.gym_booking.enums.PTBookingStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PTBookingResponseDTO {

    private Long id;

    private String sessionNote;

    private String healthNote;

    private String rejectReason;

    private String cancellationReason;

    private PTBookingStatus status;

    private AttendanceStatus attendanceStatus;

    private LocalDateTime bookedAt;

    private LocalDateTime cancelledAt;

    private Long memberId;

    private String memberName;

    private String memberAvatarUrl;

    private String memberPhone;

    private String memberEmail;

    private Long trainerId;

    private String trainerName;

    private Long trainerTimeSlotId;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long timeSlotId;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private Long memberPackageId;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String message;
}
