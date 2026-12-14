package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.ClassBooking;
import com.gym.gym_booking.enums.ClassBookingStatus;
import com.gym.gym_booking.enums.GymClassStatus;
import com.gym.gym_booking.enums.PTBookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ClassBookingRepository extends JpaRepository<ClassBooking, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT booking FROM ClassBooking booking WHERE booking.id = :id")
    Optional<ClassBooking> findByIdForUpdate(@Param("id") Long id);

    List<ClassBooking> findByGymClassIdAndStatusOrderByMemberPackageIdAscIdAsc(Long gymClassId, ClassBookingStatus status);

    long countByGymClassIdAndStatusNot(Long gymClassId, ClassBookingStatus status);

    @Query("SELECT booking.gymClass.id FROM ClassBooking booking WHERE booking.id = :id")
    Optional<Long> findGymClassIdByBookingId(@Param("id") Long id);

    @Query("SELECT cb FROM ClassBooking cb WHERE cb.member.id = :memberId AND cb.status = :status")
    List<ClassBooking> findByMemberIdAndStatus(
            @Param("memberId") Long memberId,
            @Param("status") ClassBookingStatus status
    );

    @Query("SELECT cb FROM ClassBooking cb WHERE cb.gymClass.trainer.id = :trainerId AND cb.status = :status")
    List<ClassBooking> findByTrainerIdAndStatus(
            @Param("trainerId") Long trainerId,
            @Param("status") ClassBookingStatus status
    );

    @Query("SELECT COUNT(cb) > 0 FROM ClassBooking cb WHERE cb.member.id = :memberId AND cb.gymClass.trainer.id = :trainerId AND cb.status = :status")
    boolean existsActiveBookingBetween(
            @Param("memberId") Long memberId,
            @Param("trainerId") Long trainerId,
            @Param("status") ClassBookingStatus status
    );
    @EntityGraph(attributePaths = {"member", "memberPackage", "gymClass", "gymClass.classType", "gymClass.trainer", "gymClass.room"})
    @Query("SELECT cb FROM ClassBooking cb WHERE cb.id = :id")
    Optional<ClassBooking> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"member", "memberPackage", "gymClass", "gymClass.classType", "gymClass.trainer", "gymClass.room"})
    Page<ClassBooking> findByMemberId(
            Long memberId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"member", "memberPackage", "gymClass", "gymClass.classType", "gymClass.trainer", "gymClass.room"})
    Page<ClassBooking> findByMemberIdAndStatus(
            Long memberId,
            ClassBookingStatus status,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"member", "memberPackage", "gymClass", "gymClass.classType", "gymClass.trainer", "gymClass.room"})
    Page<ClassBooking> findByGymClassId(
            Long gymClassId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"member", "memberPackage", "gymClass", "gymClass.classType", "gymClass.trainer", "gymClass.room"})
    Page<ClassBooking> findByGymClassIdAndStatus(
            Long gymClassId,
            ClassBookingStatus status,
            Pageable pageable
    );

    boolean existsByMemberIdAndGymClassIdAndStatus(
            Long memberId,
            Long gymClassId,
            ClassBookingStatus status
    );
    List<ClassBooking> findByMemberIdOrderByGymClassStartTimeAsc(
        Long memberId
    );

    @Query("""
        SELECT DISTINCT cb.member.id
        FROM ClassBooking cb
        WHERE cb.gymClass.id = :gymClassId
          AND cb.status = :status
        ORDER BY cb.member.id ASC
        """)
    List<Long> findDistinctMemberIdsByGymClassIdAndStatus(
            @Param("gymClassId") Long gymClassId,
            @Param("status") ClassBookingStatus status
    );

    @Query("""
        SELECT COUNT(cb) > 0
        FROM ClassBooking cb
        WHERE cb.member.id IN :memberIds
          AND cb.status IN :bookingStatuses
          AND (:excludeClassId IS NULL OR cb.gymClass.id <> :excludeClassId)
          AND cb.gymClass.status IN :classStatuses
          AND cb.gymClass.startTime < :endTime
          AND cb.gymClass.endTime > :startTime
        """)
    boolean existsOverlappingActiveBooking(
            @Param("memberIds") Collection<Long> memberIds,
            @Param("bookingStatuses") Collection<ClassBookingStatus> bookingStatuses,
            @Param("classStatuses") Collection<GymClassStatus> classStatuses,
            @Param("excludeClassId") Long excludeClassId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime
    );

    @Query("""
        SELECT first, second
        FROM ClassBooking first
        JOIN FETCH first.gymClass
        JOIN FETCH first.member
        JOIN ClassBooking second ON first.id < second.id
        JOIN FETCH second.gymClass
        WHERE first.member.id = second.member.id
          AND first.status = :confirmedStatus
          AND second.status = :confirmedStatus
          AND first.gymClass.status IN :activeClassStatuses
          AND second.gymClass.status IN :activeClassStatuses
          AND first.gymClass.startTime < second.gymClass.endTime
          AND second.gymClass.startTime < first.gymClass.endTime
        ORDER BY first.id, second.id
        """)
    List<Object[]> findMemberClassScheduleConflicts(
            @Param("confirmedStatus") ClassBookingStatus confirmedStatus,
            @Param("activeClassStatuses") Collection<GymClassStatus> activeClassStatuses
    );

    @Query("""
        SELECT cb, pb
        FROM ClassBooking cb
        JOIN FETCH cb.gymClass
        JOIN FETCH cb.member
        JOIN PTBooking pb ON cb.member.id = pb.member.id
        JOIN FETCH pb.trainerTimeSlot
        WHERE cb.status = :confirmedClassStatus
          AND cb.gymClass.status IN :activeClassStatuses
          AND pb.status IN :activePtStatuses
          AND cb.gymClass.startTime < pb.trainerTimeSlot.endTime
          AND pb.trainerTimeSlot.startTime < cb.gymClass.endTime
        ORDER BY cb.id, pb.id
        """)
    List<Object[]> findMemberClassPtScheduleConflicts(
            @Param("confirmedClassStatus") ClassBookingStatus confirmedClassStatus,
            @Param("activeClassStatuses") Collection<GymClassStatus> activeClassStatuses,
            @Param("activePtStatuses") Collection<PTBookingStatus> activePtStatuses
    );
}
