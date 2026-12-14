package com.gym.gym_booking.dto.member_package;

import com.gym.gym_booking.enums.MemberPackageStatus;

import java.time.LocalDate;

public record MemberPackagePurchaseResponseDTO(
        Long id,
        Long memberPackageId,
        Long packageId,
        LocalDate startDate,
        LocalDate endDate,
        Integer sessionsRemaining,
        MemberPackageStatus status,
        Long transactionId,
        String transactionCode
) {}
