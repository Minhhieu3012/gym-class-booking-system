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
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface GymClassRepository
        extends JpaRepository<GymClass, Long>,
        JpaSpecificationExecutor<GymClass> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT resource FROM GymClass resource WHERE resource.id = :id")
    Optional<GymClass> findByIdForUpdate(@Param("id") Long id);

    @Query("""
        SELECT first, second FROM GymClass first JOIN GymClass second ON first.id < second.id
        WHERE first.status IN :statuses AND second.status IN :statuses
          AND first.startTime < second.endTime AND second.startTime < first.endTime
          AND (first.room.id = second.room.id OR first.trainer.id = second.trainer.id)
        ORDER BY first.id, second.id
        """)
    java.util.List<Object[]> findScheduleConflicts(@Param("statuses") java.util.Collection<GymClassStatus> statuses);

    /*
     * CHECK TRAINER OVERLAP
     * Hai khoảng thời gian bị overlap khi:
             existing.start < new.end
             AND
             existing.end > new.start
     * CANCELLED không được tính là trùng lịch.
     */
    @Query("""
        SELECT COUNT(g) > 0
        FROM GymClass g
        WHERE g.trainer.id = :trainerId
          AND g.status <> :cancelledStatus
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsTrainerTimeOverlap(
            @Param("trainerId") Long trainerId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("cancelledStatus") GymClassStatus cancelledStatus
    );


    /*
     * CHECK ROOM OVERLAP
     */
    @Query("""
        SELECT COUNT(g) > 0
        FROM GymClass g
        WHERE g.room.id = :roomId
          AND g.status <> :cancelledStatus
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsRoomTimeOverlap(
            @Param("roomId") Long roomId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("cancelledStatus") GymClassStatus cancelledStatus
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
          AND g.status <> :cancelledStatus
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsTrainerTimeOverlapForUpdate(
            @Param("trainerId") Long trainerId,
            @Param("classId") Long classId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("cancelledStatus") GymClassStatus cancelledStatus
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
          AND g.status <> :cancelledStatus
          AND g.startTime < :endTime
          AND g.endTime > :startTime
    """)
    boolean existsRoomTimeOverlapForUpdate(
            @Param("roomId") Long roomId,
            @Param("classId") Long classId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("cancelledStatus") GymClassStatus cancelledStatus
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