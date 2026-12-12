package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.ProgressNote;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProgressNoteRepository extends JpaRepository<ProgressNote, Long> {

    Page<ProgressNote> findByTrainerId(Long trainerId, Pageable pageable);

    Page<ProgressNote> findByMemberId(Long memberId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT note FROM ProgressNote note WHERE note.id = :id")
    Optional<ProgressNote> findByIdForUpdate(@Param("id") Long id);
}
