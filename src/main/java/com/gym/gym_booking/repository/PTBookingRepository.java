package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.PTBooking;
import com.gym.gym_booking.enums.PTBookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PTBookingRepository extends JpaRepository<PTBooking, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT booking FROM PTBooking booking WHERE booking.id = :id")
    Optional<PTBooking> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT booking.trainerTimeSlot.id FROM PTBooking booking WHERE booking.id = :id")
    Optional<Long> findTimeSlotIdByBookingId(@Param("id") Long id);

    List<PTBooking> findByMemberIdAndStatus(Long memberId, PTBookingStatus status);

    List<PTBooking> findByTrainerIdAndStatus(Long trainerId, PTBookingStatus status);

    boolean existsByMemberIdAndTrainerIdAndStatus(Long memberId, Long trainerId, PTBookingStatus status);

    Page<PTBooking> findByMemberId(
            Long memberId,
            Pageable pageable
    );

    Page<PTBooking> findByMemberIdAndStatus(
            Long memberId,
            PTBookingStatus status,
            Pageable pageable
    );

    Page<PTBooking> findByTrainerId(
            Long trainerId,
            Pageable pageable
    );

    Page<PTBooking> findByTrainerIdAndStatus(
            Long trainerId,
            PTBookingStatus status,
            Pageable pageable
    );

    boolean existsByTrainerTimeSlotIdAndStatus(
            Long trainerTimeSlotId,
            PTBookingStatus status
    );
    List<PTBooking> findByMemberIdOrderByTrainerTimeSlotStartTimeAsc(
            Long memberId
    );
}
