package com.gym.gym_booking.service;

import com.gym.gym_booking.dto.ptbooking.PTBookingCancelRequestDTO;
import com.gym.gym_booking.dto.ptbooking.PTBookingCreateRequestDTO;
import com.gym.gym_booking.dto.ptbooking.PTBookingDecisionRequestDTO;
import com.gym.gym_booking.dto.ptbooking.PTBookingRescheduleRequestDTO;
import com.gym.gym_booking.dto.ptbooking.PTBookingResponseDTO;
import com.gym.gym_booking.dto.classbooking.AttendanceUpdateRequestDTO;
import com.gym.gym_booking.enums.PTBookingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PTBookingService {

    PTBookingResponseDTO createBooking(
            PTBookingCreateRequestDTO request
    );

    Page<PTBookingResponseDTO> getMyBookings(
            PTBookingStatus status,
            Pageable pageable
    );

    PTBookingResponseDTO getMyBookingById(Long id);

    Page<PTBookingResponseDTO> getTrainerBookings(
            PTBookingStatus status,
            Pageable pageable
    );

    PTBookingResponseDTO getBookingById(Long id);

    PTBookingResponseDTO approveBooking(Long id);

    PTBookingResponseDTO rejectBooking(
            Long id,
            PTBookingDecisionRequestDTO request
    );

    PTBookingResponseDTO cancelBooking(
            Long id,
            PTBookingCancelRequestDTO request
    );

    PTBookingResponseDTO rescheduleBooking(
            Long id,
            PTBookingRescheduleRequestDTO request
    );

    PTBookingResponseDTO updateAttendance(
            Long id,
            AttendanceUpdateRequestDTO request
    );
}