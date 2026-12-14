package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.PTBooking;
import com.gym.gym_booking.enums.PTBookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PTBookingRepository extends JpaRepository<PTBooking, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT booking FROM PTBooking booking WHERE booking.id = :id")
    Optional<PTBooking> findByIdForUpdate(@Param("id") Long id);

    interface RescheduleLookup {
        Long getMemberId();
        Long getTimeSlotId();
    }

    @Query("SELECT booking.trainerTimeSlot.id FROM PTBooking booking WHERE booking.id = :id")
    Optional<Long> findTimeSlotIdByBookingId(@Param("id") Long id);

    @Query("SELECT booking.member.id AS memberId, booking.trainerTimeSlot.id AS timeSlotId FROM PTBooking booking WHERE booking.id = :id")
    Optional<RescheduleLookup> findRescheduleLookupByBookingId(@Param("id") Long id);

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

    @EntityGraph(attributePaths = "trainerTimeSlot")
    List<PTBooking> findByTrainerTimeSlotIdInAndStatusIn(
            Collection<Long> trainerTimeSlotIds,
            Collection<PTBookingStatus> statuses
    );

    @Query("""
        SELECT COUNT(pb) > 0
        FROM PTBooking pb
        WHERE pb.member.id IN :memberIds
          AND pb.status IN :statuses
          AND (:excludeBookingId IS NULL OR pb.id <> :excludeBookingId)
          AND pb.trainerTimeSlot.startTime < :endTime
          AND pb.trainerTimeSlot.endTime > :startTime
        """)
    boolean existsOverlappingActiveBooking(
            @Param("memberIds") Collection<Long> memberIds,
            @Param("statuses") Collection<PTBookingStatus> statuses,
            @Param("excludeBookingId") Long excludeBookingId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime
    );

    @Query("""
        SELECT first, second
        FROM PTBooking first
        JOIN FETCH first.trainerTimeSlot
        JOIN FETCH first.member
        JOIN PTBooking second ON first.id < second.id
        JOIN FETCH second.trainerTimeSlot
        WHERE first.member.id = second.member.id
          AND first.status IN :activeStatuses
          AND second.status IN :activeStatuses
          AND first.trainerTimeSlot.startTime < second.trainerTimeSlot.endTime
          AND second.trainerTimeSlot.startTime < first.trainerTimeSlot.endTime
        ORDER BY first.id, second.id
        """)
    List<Object[]> findMemberPtScheduleConflicts(
            @Param("activeStatuses") Collection<PTBookingStatus> activeStatuses
    );
}
