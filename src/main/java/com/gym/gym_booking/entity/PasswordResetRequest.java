package com.gym.gym_booking.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Column;
import java.time.Instant;

@Entity
@Table(name = "password_reset_requests")
public class PasswordResetRequest {
    @Id @Column(length = 64)
    private String requestKey;
    @Column(nullable = false)
    private Instant requestedAt;
    @Column(length = 64, unique = true)
    private String tokenHash;
    private Long userId;
    private Instant expiresAt;
}
