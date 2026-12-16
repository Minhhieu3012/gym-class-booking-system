package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.Transaction;
import com.gym.gym_booking.enums.TransactionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TransactionRepository
        extends JpaRepository<Transaction, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT resource FROM Transaction resource WHERE resource.id = :id")
    Optional<Transaction> findByIdForUpdate(@Param("id") Long id);

    Optional<Transaction> findByTransactionCode(String transactionCode);

    boolean existsByTransactionCode(String transactionCode);

    Page<Transaction> findByMemberId(
            Long memberId,
            Pageable pageable
    );

    Page<Transaction> findByMemberIdAndStatus(
            Long memberId,
            TransactionStatus status,
            Pageable pageable
    );
    Page<Transaction> findByStatus(
            TransactionStatus status,
            Pageable pageable
    );
}