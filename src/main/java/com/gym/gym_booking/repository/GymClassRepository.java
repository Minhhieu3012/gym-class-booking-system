package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.GymClass;
import com.gym.gym_booking.enums.GymClassStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface GymClassRepository
        extends JpaRepository<GymClass, Long>,
        JpaSpecificationExecutor<GymClass> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT resource FROM GymClass resource WHERE resource.id = :id")
    Optional<GymClass> findByIdForUpdate(@Param("id") Long id);

    @Query("""
        SELECT first, second FROM GymClass first
        JOIN FETCH first.room
        JOIN FETCH first.trainer
        JOIN GymClass second ON first.id < second.id
        JOIN FETCH second.room
        JOIN FETCH second.trainer
        WHERE first.status IN :statuses AND second.status IN :statuses
          AND first.startTime < second.endTime AND second.startTime < first.endTime
          AND (first.room.id = second.room.id OR first.trainer.id = second.trainer.id)
        ORDER BY first.id, second.id
        """)
    java.util.List<Object[]> findScheduleConflicts(@Param("statuses") Collection<GymClassStatus> statuses);

    @Query("""
        SELECT gymClass, slot FROM GymClass gymClass
        JOIN FETCH gymClass.trainer
        JOIN TrainerTimeSlot slot ON gymClass.trainer.id = slot.trainer.id
        WHERE gymClass.status IN :classStatuses AND slot.status IN :slotStatuses
          AND gymClass.startTime < slot.endTime AND slot.startTime < gymClass.endTime
        ORDER BY gymClass.id, slot.id
        """)
    java.util.List<Object[]> findTrainerPtScheduleConflicts(
            @Param("classStatuses") Collection<GymClassStatus> classStatuses,
            @Param("slotStatuses") Collection<com.gym.gym_booking.enums.TimeSlotStatus> slotStatuses
    );

    /*
     * CHECK TRAINER OVERLAP
     * Only active classes (SCHEDULED, FULL) occupy the schedule.
     */
    @Query("""
        SELECT COUNT(g) > 0
        FROM GymClass g
        WHERE g.trainer.id = :trainerId
          AND g.status IN :activeStatuses
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsTrainerTimeOverlap(
            @Param("trainerId") Long trainerId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("activeStatuses") Collection<GymClassStatus> activeStatuses
    );


    /*
     * CHECK ROOM OVERLAP
     */
    @Query("""
        SELECT COUNT(g) > 0
        FROM GymClass g
        WHERE g.room.id = :roomId
          AND g.status IN :activeStatuses
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsRoomTimeOverlap(
            @Param("roomId") Long roomId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("activeStatuses") Collection<GymClassStatus> activeStatuses
    );


    /*
     * CHECK TRAINER OVERLAP
     * WHEN UPDATE
     * Loại chính class hiện tại ra khỏi query.
     */
    @Query("""
        SELECT COUNT(g) > 0
        FROM GymClass g
        WHERE g.trainer.id = :trainerId
          AND g.id <> :classId
          AND g.status IN :activeStatuses
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsTrainerTimeOverlapForUpdate(
            @Param("trainerId") Long trainerId,
            @Param("classId") Long classId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("activeStatuses") Collection<GymClassStatus> activeStatuses
    );


    /*
     * CHECK ROOM OVERLAP
     * WHEN UPDATE
     */
    @Query("""
        SELECT COUNT(g) > 0
        FROM GymClass g
        WHERE g.room.id = :roomId
          AND g.id <> :classId
          AND g.status IN :activeStatuses
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsRoomTimeOverlapForUpdate(
            @Param("roomId") Long roomId,
            @Param("classId") Long classId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("activeStatuses") Collection<GymClassStatus> activeStatuses
    );
    Page<GymClass> findByStatusInAndStartTimeAfterOrderByStartTimeAsc(
            java.util.Collection<GymClassStatus> statuses,
            LocalDateTime startTime,
            Pageable pageable
    );

    long countByStatusInAndStartTimeAfter(
            java.util.Collection<GymClassStatus> statuses,
            LocalDateTime startTime
    );
}