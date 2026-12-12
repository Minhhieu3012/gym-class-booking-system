package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.Feedback;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeedbackRepository extends JpaRepository<Feedback, Long> {
    @Query("""
            SELECT feedback FROM Feedback feedback
            WHERE (:category IS NULL OR LOWER(feedback.category) = :category)
              AND (:status IS NULL OR feedback.status = :status)
            """)
    Page<Feedback> findFiltered(@Param("category") String category, @Param("status") Feedback.Status status,
            Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT feedback FROM Feedback feedback WHERE feedback.id = :id")
    Optional<Feedback> findForUpdate(@Param("id") Long id);
}
