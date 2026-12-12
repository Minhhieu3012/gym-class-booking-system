package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.Room;
import com.gym.gym_booking.enums.RoomStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT room FROM Room room WHERE room.id = :id")
    Optional<Room> findByIdForUpdate(@Param("id") Long id);

    Page<Room> findByStatus(
            RoomStatus status,
            Pageable pageable
    );

    boolean existsByNameIgnoreCase(String name);
}
