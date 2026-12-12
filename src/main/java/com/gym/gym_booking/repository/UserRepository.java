package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByPhone(String phone);

    Optional<User> findByEmail(String email);

    List<User> findAllByEmailIgnoreCase(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT account FROM User account WHERE account.id = :id")
    Optional<User> findByIdForPasswordReset(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT account FROM User account WHERE account.email = :email")
    Optional<User> findByEmailForPasswordUpdate(@Param("email") String email);

    Optional<User> findByEmailAndStatus(String email, UserStatus status);

    Optional<User> findByPhoneAndStatus(String phone, UserStatus status);

    Optional<User> findByPhoneOrEmail(String phone, String email);

    boolean existsByPhone(String phone);

    boolean existsByEmail(String email);

    boolean existsByRole(UserRole role);

    @Query("""
    SELECT u
    FROM User u
    WHERE (:role IS NULL OR u.role = :role)
      AND (:status IS NULL OR u.status = :status)
      AND (
            :keyword IS NULL
            OR :keyword = ''
            OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
            OR LOWER(u.phone) LIKE LOWER(CONCAT('%', :keyword, '%'))
            OR LOWER(u.address) LIKE LOWER(CONCAT('%', :keyword, '%'))
          )
    """)
    Page<User> searchUsers(
            @Param("role") UserRole role,
            @Param("status") UserStatus status,
            @Param("keyword") String keyword,
            Pageable pageable
    );

    Page<User> findByRole(UserRole role, Pageable pageable);

    Page<User> findByStatus(UserStatus status, Pageable pageable);

    @Query("""
        SELECT member FROM User member
        WHERE member.role = com.gym.gym_booking.enums.UserRole.MEMBER
          AND (:memberId IS NULL OR member.id = :memberId)
          AND (
            EXISTS (
                SELECT 1 FROM ClassBooking booking
                WHERE booking.member = member AND booking.gymClass.trainer.id = :trainerId
                  AND booking.status IN (com.gym.gym_booking.enums.ClassBookingStatus.CONFIRMED,
                                         com.gym.gym_booking.enums.ClassBookingStatus.COMPLETED)
            ) OR EXISTS (
                SELECT 1 FROM PTBooking booking
                WHERE booking.member = member AND booking.trainer.id = :trainerId
                  AND booking.status IN (com.gym.gym_booking.enums.PTBookingStatus.CONFIRMED,
                                         com.gym.gym_booking.enums.PTBookingStatus.COMPLETED)
            )
          )
        ORDER BY member.fullName, member.id
        """)
    List<User> findTrainingMembers(@Param("trainerId") Long trainerId, @Param("memberId") Long memberId);

}
