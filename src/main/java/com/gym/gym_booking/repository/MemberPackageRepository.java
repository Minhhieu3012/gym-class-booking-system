package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.MemberPackage;
import com.gym.gym_booking.enums.MemberPackageStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MemberPackageRepository
        extends JpaRepository<MemberPackage, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT resource FROM MemberPackage resource WHERE resource.id = :id")
    Optional<MemberPackage> findByIdForUpdate(@Param("id") Long id);

    Page<MemberPackage> findByMemberId(
            Long memberId,
            Pageable pageable
    );

    Page<MemberPackage> findByMemberIdAndStatus(
            Long memberId,
            MemberPackageStatus status,
            Pageable pageable
    );

    Optional<MemberPackage> findByIdAndMemberId(
            Long id,
            Long memberId
    );

    Page<MemberPackage> findByStatus(
            MemberPackageStatus status,
            Pageable pageable
    );
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<MemberPackage> findByStatusAndEndDateBeforeOrderByIdAsc(
            MemberPackageStatus status,
            LocalDate date
    );
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<MemberPackage> findFirstByMemberIdAndStatusAndSessionsRemainingGreaterThanAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByEndDateAscIdAsc(
            Long memberId,
            MemberPackageStatus status,
            Integer sessionsRemaining,
            LocalDate startDate,
            LocalDate endDate
    );
}