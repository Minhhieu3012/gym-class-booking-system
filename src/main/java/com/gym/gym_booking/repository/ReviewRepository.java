package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ReviewRepository extends JpaRepository<Review, Long> {

    boolean existsByClassBookingId(Long classBookingId);

    boolean existsByPtBookingId(Long ptBookingId);

    @Query("""
        SELECT r FROM Review r
        LEFT JOIN FETCH r.member
        LEFT JOIN FETCH r.classBooking cb
        LEFT JOIN FETCH cb.gymClass
        LEFT JOIN FETCH r.ptBooking pb
        LEFT JOIN FETCH pb.trainer
        WHERE r.id = :id
    """)
    Optional<Review> findByIdWithDetails(@Param("id") Long id);

    @Query("""
        SELECT r FROM Review r
        LEFT JOIN FETCH r.member m
        WHERE (:rating IS NULL OR r.rating = :rating)
          AND (:hidden IS NULL OR r.hidden = :hidden)
        ORDER BY r.createdAt DESC
    """)
    Page<Review> findAllFiltered(
        @Param("rating") Integer rating,
        @Param("hidden") Boolean hidden,
        Pageable pageable
    );
}
