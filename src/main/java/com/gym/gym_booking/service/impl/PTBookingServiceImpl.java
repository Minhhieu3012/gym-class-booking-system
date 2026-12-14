package com.gym.gym_booking.service.impl;

import com.gym.gym_booking.dto.class_booking.AttendanceUpdateRequestDTO;
import com.gym.gym_booking.dto.pt_booking.*;
import com.gym.gym_booking.entity.MemberPackage;
import com.gym.gym_booking.entity.PTBooking;
import com.gym.gym_booking.entity.TrainerTimeSlot;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.AttendanceStatus;
import com.gym.gym_booking.enums.ClassBookingStatus;
import com.gym.gym_booking.enums.GymClassStatus;
import com.gym.gym_booking.enums.MemberPackageStatus;
import com.gym.gym_booking.enums.PTBookingStatus;
import com.gym.gym_booking.enums.TimeSlotStatus;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.exception.PTBookingCancellationDeadlineException;
import com.gym.gym_booking.repository.ClassBookingRepository;
import com.gym.gym_booking.repository.GymClassRepository;
import com.gym.gym_booking.repository.MemberPackageRepository;
import com.gym.gym_booking.repository.PTBookingRepository;
import com.gym.gym_booking.repository.TrainerTimeSlotRepository;
import com.gym.gym_booking.repository.UserRepository;
import com.gym.gym_booking.service.PTBookingService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
public class PTBookingServiceImpl implements PTBookingService {

    private static final List<GymClassStatus> ACTIVE_CLASS_STATUSES =
            List.of(GymClassStatus.SCHEDULED, GymClassStatus.FULL);
    private static final List<ClassBookingStatus> OCCUPIED_CLASS_BOOKING_STATUSES =
            List.of(ClassBookingStatus.CONFIRMED, ClassBookingStatus.COMPLETED);
    private static final List<PTBookingStatus> OCCUPIED_PT_BOOKING_STATUSES =
            List.of(PTBookingStatus.PENDING, PTBookingStatus.CONFIRMED, PTBookingStatus.COMPLETED);

    private final PTBookingRepository ptBookingRepository;
    private final TrainerTimeSlotRepository trainerTimeSlotRepository;
    private final MemberPackageRepository memberPackageRepository;
    private final GymClassRepository gymClassRepository;
    private final ClassBookingRepository classBookingRepository;
    private final UserRepository userRepository;
    private final com.gym.gym_booking.service.NotificationService notificationService;
    private final Clock bookingClock;

    public PTBookingServiceImpl(
            PTBookingRepository ptBookingRepository,
            TrainerTimeSlotRepository trainerTimeSlotRepository,
            MemberPackageRepository memberPackageRepository,
            GymClassRepository gymClassRepository,
            ClassBookingRepository classBookingRepository,
            UserRepository userRepository,
            com.gym.gym_booking.service.NotificationService notificationService,
            Clock bookingClock
    ) {
        this.ptBookingRepository = ptBookingRepository;
        this.trainerTimeSlotRepository = trainerTimeSlotRepository;
        this.memberPackageRepository = memberPackageRepository;
        this.gymClassRepository = gymClassRepository;
        this.classBookingRepository = classBookingRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.bookingClock = bookingClock;
    }

    @Override
    @Transactional
    public PTBookingResponseDTO createBooking(
            PTBookingCreateRequestDTO request
    ) {
        User member = getCurrentUser();
        validateMember(member);

        if (request == null || request.getTrainerTimeSlotId() == null) {
            throw new RuntimeException("Trainer time slot ID is required");
        }

        if (request.getSessionNote() == null
                || request.getSessionNote().trim().isEmpty()) {
            throw new RuntimeException("Session note is required");
        }

        TrainerTimeSlot slot = trainerTimeSlotRepository
                .findByIdForUpdate(request.getTrainerTimeSlotId())
                .orElseThrow(() ->
                        new RuntimeException("Trainer time slot not found")
                );

        if (slot.getStatus() != TimeSlotStatus.AVAILABLE) {
            throw new RuntimeException(
                    "Trainer time slot is not available"
            );
        }

        if (slot.getTrainer() == null) {
            throw new RuntimeException("Trainer not found");
        }

        User trainer = slot.getTrainer();

        if (request.getTrainerId() != null
                && !trainer.getId().equals(request.getTrainerId())) {
            throw new RuntimeException(
                    "Time slot does not belong to the specified trainer"
            );
        }

        if (trainer.getRole() != UserRole.TRAINER
                || trainer.getStatus() != UserStatus.ACTIVE) {
            throw new RuntimeException(
                    "Trainer is not available"
            );
        }

        if (!slot.getStartTime().isAfter(LocalDateTime.now())) {
            throw new RuntimeException(
                    "Cannot book a time slot that has already started"
            );
        }

        // Level 2 lock: lock member & trainer users in ascending ID order before Level 4 MemberPackage.
        lockUsersInOrder(member.getId(), trainer.getId());

        boolean alreadyBooked =
                ptBookingRepository
                        .existsByTrainerTimeSlotIdAndStatus(
                                slot.getId(),
                                PTBookingStatus.PENDING
                        )
                        || ptBookingRepository
                        .existsByTrainerTimeSlotIdAndStatus(
                                slot.getId(),
                                PTBookingStatus.CONFIRMED
                        );

        if (alreadyBooked) {
            throw new RuntimeException(
                    "This time slot has already been booked"
            );
        }

        validateNoScheduleConflicts(member.getId(), trainer.getId(), slot, null);

        MemberPackage memberPackage;

        if (request.getMemberPackageId() != null) {

            memberPackage = memberPackageRepository
                    .findByIdForUpdate(request.getMemberPackageId())
                    .orElseThrow(() ->
                            new RuntimeException(
                                    "Member package not found"
                            )
                    );

            validateMemberPackage(memberPackage, member);

        } else {
            memberPackage = findEligibleMemberPackage(member);
        }

        memberPackage.setSessionsRemaining(
                memberPackage.getSessionsRemaining() - 1
        );

        memberPackageRepository.save(memberPackage);

        PTBooking booking = new PTBooking();

        booking.setMember(member);
        booking.setTrainer(trainer);
        booking.setTrainerTimeSlot(slot);
        booking.setMemberPackage(memberPackage);

        booking.setSessionNote(
                request.getSessionNote().trim()
        );

        if (request.getHealthNote() != null) {
            booking.setHealthNote(
                    request.getHealthNote().trim()
            );
        }

        booking.setStatus(PTBookingStatus.PENDING);
        booking.setAttendanceStatus(
                AttendanceStatus.NOT_MARKED
        );

        slot.setStatus(TimeSlotStatus.BOOKED);
        trainerTimeSlotRepository.save(slot);

        PTBooking saved = ptBookingRepository.save(booking);

        try {
            notificationService.createNotification(
                    trainer,
                    "Học viên " + member.getFullName() + " vừa gửi yêu cầu đặt lịch tập PT 1-1 với bạn.",
                    com.gym.gym_booking.enums.NotificationType.PT_REQUEST
            );
            notificationService.createNotification(
                    member,
                    "Yêu cầu đặt lịch PT 1-1 với HLV " + trainer.getFullName() + " đã được gửi thành công.",
                    com.gym.gym_booking.enums.NotificationType.PT_REQUEST
            );
        } catch (Exception ignored) {}

        return mapToResponse(saved);
    }

    @Override
    public Page<PTBookingResponseDTO> getMyBookings(
            PTBookingStatus status,
            Pageable pageable
    ) {
        User member = getCurrentUser();
        validateMember(member);

        Page<PTBooking> bookings;

        if (status == null) {
            bookings = ptBookingRepository
                    .findByMemberId(member.getId(), pageable);
        } else {
            bookings = ptBookingRepository
                    .findByMemberIdAndStatus(
                            member.getId(),
                            status,
                            pageable
                    );
        }

        return bookings.map(this::mapToResponse);
    }

    @Override
    public PTBookingResponseDTO getMyBookingById(Long id) {

        User member = getCurrentUser();
        validateMember(member);

        PTBooking booking = findBookingById(id);

        if (!booking.getMember().getId().equals(member.getId())) {
            throw new RuntimeException(
                    "You cannot access this booking"
            );
        }

        return mapToResponse(booking);
    }

    @Override
    public Page<PTBookingResponseDTO> getTrainerBookings(
            PTBookingStatus status,
            Pageable pageable
    ) {
        User trainer = getCurrentUser();
        validateTrainer(trainer);

        Page<PTBooking> bookings;

        if (status == null) {
            bookings = ptBookingRepository
                    .findByTrainerId(trainer.getId(), pageable);
        } else {
            bookings = ptBookingRepository
                    .findByTrainerIdAndStatus(
                            trainer.getId(),
                            status,
                            pageable
                    );
        }

        return bookings.map(this::mapToResponse);
    }

    @Override
    public PTBookingResponseDTO getBookingById(Long id) {

        User currentUser = getCurrentUser();

        if (currentUser.getRole() != UserRole.TRAINER
                && currentUser.getRole() != UserRole.ADMIN) {
            throw new RuntimeException(
                    "Only TRAINER or ADMIN can access this booking"
            );
        }

        PTBooking booking = findBookingById(id);

        if (currentUser.getRole() == UserRole.TRAINER
                && !booking.getTrainer().getId()
                .equals(currentUser.getId())) {

            throw new RuntimeException(
                    "Trainer can only access their own bookings"
            );
        }

        return mapToResponse(booking);
    }

    @Override
    @Transactional
    public PTBookingResponseDTO approveBooking(Long id) {

        User trainer = getCurrentUser();
        validateTrainer(trainer);

        PTBooking booking = findBookingForUpdate(id);

        if (!booking.getTrainer().getId()
                .equals(trainer.getId())) {

            throw new RuntimeException(
                    "Trainer can only approve their own bookings"
            );
        }

        if (booking.getStatus() != PTBookingStatus.PENDING) {
            throw new RuntimeException(
                    "Only PENDING booking can be approved"
            );
        }

        if (!booking.getTrainerTimeSlot().getStartTime()
                .isAfter(LocalDateTime.now())) {

            throw new RuntimeException(
                    "Cannot approve a booking whose time slot has started"
            );
        }

        // Level 2 lock: lock member & trainer users in ascending ID order.
        lockUsersInOrder(booking.getMember().getId(), trainer.getId());
        validateNoScheduleConflicts(
                booking.getMember().getId(),
                trainer.getId(),
                booking.getTrainerTimeSlot(),
                booking.getId()
        );

        booking.setStatus(PTBookingStatus.CONFIRMED);
        booking.setRejectReason(null);

        PTBooking saved = ptBookingRepository.save(booking);

        try {
            notificationService.createNotification(
                    booking.getMember(),
                    "HLV " + trainer.getFullName() + " đã chấp nhận yêu cầu đặt lịch PT 1-1 của bạn!",
                    com.gym.gym_booking.enums.NotificationType.PT_ACCEPTED
            );
        } catch (Exception ignored) {}

        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public PTBookingResponseDTO rejectBooking(
            Long id,
            PTBookingDecisionRequestDTO request
    ) {
        User trainer = getCurrentUser();
        validateTrainer(trainer);

        PTBooking booking = findBookingForUpdate(id);

        if (!booking.getTrainer().getId()
                .equals(trainer.getId())) {

            throw new RuntimeException(
                    "Trainer can only reject their own bookings"
            );
        }

        if (booking.getStatus() != PTBookingStatus.PENDING) {
            throw new RuntimeException(
                    "Only PENDING booking can be rejected"
            );
        }

        String reason = null;

        if (request != null
                && request.getRejectReason() != null) {

            reason = request.getRejectReason().trim();
        }

        if (reason == null || reason.isEmpty()) {
            throw new RuntimeException(
                    "Reject reason is required"
            );
        }

        booking.setRejectReason(reason);
        booking.setStatus(PTBookingStatus.REJECTED);

        restoreMemberPackage(booking);
        releaseTimeSlot(booking);

        PTBooking savedRejected = ptBookingRepository.save(booking);

        try {
            notificationService.createNotification(
                    booking.getMember(),
                    "HLV " + trainer.getFullName() + " đã từ chối yêu cầu đặt lịch PT 1-1. Lý do: " + reason,
                    com.gym.gym_booking.enums.NotificationType.PT_REJECTED
            );
        } catch (Exception ignored) {}

        return mapToResponse(savedRejected);
    }

    @Override
    @Transactional
    public PTBookingResponseDTO cancelBooking(
            Long id,
            PTBookingCancelRequestDTO request
    ) {
        User member = getCurrentUser();
        validateMember(member);

        PTBooking booking = findBookingForUpdate(id);

        if (!booking.getMember().getId()
                .equals(member.getId())) {

            throw new RuntimeException(
                    "You cannot cancel this booking"
            );
        }

        if (booking.getStatus() != PTBookingStatus.PENDING
                && booking.getStatus() != PTBookingStatus.CONFIRMED) {

            throw new RuntimeException(
                    "Only PENDING or CONFIRMED booking can be cancelled"
            );
        }

        Instant now = bookingClock.instant();
        ZoneId bookingZone = bookingClock.getZone();
        Instant startTime = booking.getTrainerTimeSlot().getStartTime().atZone(bookingZone).toInstant();
        if (!startTime.isAfter(now)) {
            throw new PTBookingCancellationDeadlineException(
                    "Cannot cancel a booking after its time slot has started"
            );
        }

        if (startTime.isBefore(now.plus(Duration.ofHours(24)))) {
            throw new PTBookingCancellationDeadlineException(
                    "Cannot cancel booking less than 24 hours before start time"
            );
        }

        String reason = request == null ? null : request.requestedReason();
        if (reason != null) {
            reason = reason.trim();

            if (reason.length() > 1000) {
                throw new RuntimeException(
                        "Cancellation reason cannot exceed 1000 characters"
                );
            }
        }

        booking.setStatus(PTBookingStatus.CANCELLED);
        booking.setCancelledAt(LocalDateTime.ofInstant(now, bookingZone));
        booking.setCancellationReason(reason == null || reason.isEmpty() ? null : reason);

        restoreMemberPackage(booking);
        releaseTimeSlot(booking);

        return mapToResponse(
                ptBookingRepository.save(booking)
        );
    }

    @Override
    @Transactional
    public PTBookingResponseDTO rescheduleBooking(
            Long id,
            PTBookingRescheduleRequestDTO request
    ) {
        User member = getCurrentUser();
        validateMember(member);

        if (id == null) {
            throw new RuntimeException("Booking ID is required");
        }
        if (request == null || request.getNewTimeSlotId() == null) {
            throw new RuntimeException("New time slot ID is required");
        }

        Long newTimeSlotId = request.getNewTimeSlotId();
        PTBookingRepository.RescheduleLookup lookup = ptBookingRepository.findRescheduleLookupByBookingId(id)
                .orElseThrow(() -> new RuntimeException("PT booking not found"));

        if (!lookup.getMemberId().equals(member.getId())) {
            throw new RuntimeException("You cannot reschedule this booking");
        }

        Long oldSlotId = lookup.getTimeSlotId();
        if (newTimeSlotId.equals(oldSlotId)) {
            throw new RuntimeException("New time slot must be different from current time slot");
        }

        // Level 1 lock: acquire both slots in strictly ascending ID order to guarantee zero deadlocks.
        Long lowerSlotId = Math.min(oldSlotId, newTimeSlotId);
        Long higherSlotId = Math.max(oldSlotId, newTimeSlotId);
        TrainerTimeSlot firstLocked = trainerTimeSlotRepository.findByIdForUpdate(lowerSlotId)
                .orElseThrow(() -> new RuntimeException("Trainer time slot not found"));
        TrainerTimeSlot secondLocked = trainerTimeSlotRepository.findByIdForUpdate(higherSlotId)
                .orElseThrow(() -> new RuntimeException("Trainer time slot not found"));

        TrainerTimeSlot oldSlot = oldSlotId.equals(lowerSlotId) ? firstLocked : secondLocked;
        TrainerTimeSlot newSlot = newTimeSlotId.equals(lowerSlotId) ? firstLocked : secondLocked;

        // Re-fetch booking after Level 1 locks so we read committed state and verify oldSlot still matches.
        PTBooking booking = findBookingById(id);

        if (!booking.getMember().getId().equals(member.getId())) {
            throw new RuntimeException("You cannot reschedule this booking");
        }

        if (!booking.getTrainerTimeSlot().getId().equals(oldSlotId)) {
            throw new RuntimeException("PT booking time slot has changed, please retry");
        }

        if (booking.getStatus() != PTBookingStatus.PENDING
                && booking.getStatus() != PTBookingStatus.CONFIRMED) {
            throw new RuntimeException("Only PENDING or CONFIRMED booking can be rescheduled");
        }

        Instant now = bookingClock.instant();
        ZoneId bookingZone = bookingClock.getZone();
        Instant originalStart = oldSlot.getStartTime().atZone(bookingZone).toInstant();
        if (!originalStart.isAfter(now) || originalStart.isBefore(now.plus(Duration.ofHours(24)))) {
            throw new PTBookingCancellationDeadlineException(
                    "Cannot reschedule booking less than 24 hours before start time"
            );
        }

        User trainer = booking.getTrainer();
        if (trainer == null || trainer.getRole() != UserRole.TRAINER || trainer.getStatus() != UserStatus.ACTIVE) {
            throw new RuntimeException("Trainer is not available");
        }

        if (newSlot.getStatus() != TimeSlotStatus.AVAILABLE) {
            throw new RuntimeException("New trainer time slot is not available");
        }

        if (newSlot.getTrainer() == null || !newSlot.getTrainer().getId().equals(trainer.getId())) {
            throw new RuntimeException("New time slot must belong to the same trainer");
        }

        LocalDateTime nowDateTime = LocalDateTime.ofInstant(now, bookingZone);
        if (!newSlot.getStartTime().isAfter(nowDateTime)) {
            throw new RuntimeException("Cannot reschedule to a time slot that has already started");
        }

        // Level 2 lock: lock member & trainer users in ascending ID order.
        lockUsersInOrder(member.getId(), trainer.getId());

        boolean newSlotBooked =
                ptBookingRepository.existsByTrainerTimeSlotIdAndStatus(newSlot.getId(), PTBookingStatus.PENDING)
                        || ptBookingRepository.existsByTrainerTimeSlotIdAndStatus(newSlot.getId(), PTBookingStatus.CONFIRMED);
        if (newSlotBooked) {
            throw new RuntimeException("This time slot has already been booked");
        }

        validateNoScheduleConflicts(member.getId(), trainer.getId(), newSlot, booking.getId());

        oldSlot.setStatus(TimeSlotStatus.AVAILABLE);
        newSlot.setStatus(TimeSlotStatus.BOOKED);
        booking.setTrainerTimeSlot(newSlot);

        trainerTimeSlotRepository.save(oldSlot);
        trainerTimeSlotRepository.save(newSlot);
        PTBooking saved = ptBookingRepository.save(booking);

        PTBookingResponseDTO response = mapToResponse(saved);
        response.setMessage("PT booking rescheduled successfully");
        return response;
    }

    @Override
    @Transactional
    public PTBookingResponseDTO updateAttendance(
            Long id,
            AttendanceUpdateRequestDTO request
    ) {
        User currentUser = getCurrentUser();

        if (currentUser.getRole() != UserRole.TRAINER
                && currentUser.getRole() != UserRole.ADMIN) {

            throw new RuntimeException(
                    "Only TRAINER or ADMIN can mark attendance"
            );
        }

        if (request == null
                || request.getAttendanceStatus() == null) {

            throw new RuntimeException(
                    "Attendance status is required"
            );
        }

        PTBooking booking = findBookingForUpdate(id);

        if (currentUser.getRole() == UserRole.TRAINER
                && !booking.getTrainer().getId()
                .equals(currentUser.getId())) {

            throw new RuntimeException(
                    "Trainer can only mark their own bookings"
            );
        }

        if (booking.getStatus() != PTBookingStatus.CONFIRMED) {
            throw new RuntimeException(
                    "Only CONFIRMED booking can be marked attendance"
            );
        }

        if (booking.getTrainerTimeSlot()
                .getStartTime()
                .isAfter(LocalDateTime.now())) {

            throw new RuntimeException(
                    "Cannot mark attendance before the session starts"
            );
        }

        AttendanceStatus attendanceStatus =
                request.getAttendanceStatus();

        if (attendanceStatus == AttendanceStatus.NOT_MARKED) {
            throw new RuntimeException(
                    "Attendance must be PRESENT or ABSENT"
            );
        }

        booking.setAttendanceStatus(attendanceStatus);

        if (attendanceStatus == AttendanceStatus.PRESENT) {
            booking.setStatus(PTBookingStatus.COMPLETED);
        } else {
            booking.setStatus(PTBookingStatus.NO_SHOW);
        }

        return mapToResponse(
                ptBookingRepository.save(booking)
        );
    }

    private MemberPackage findEligibleMemberPackage(User member) {
        LocalDate today = LocalDate.now();

        return memberPackageRepository
                .findFirstByMemberIdAndStatusAndSessionsRemainingGreaterThanAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByEndDateAscIdAsc(
                        member.getId(), MemberPackageStatus.ACTIVE, 0, today, today
                )
                .orElseThrow(() -> new RuntimeException("No eligible member package available"));
    }

    private void validateMemberPackage(
            MemberPackage memberPackage,
            User member
    ) {
        if (!memberPackage.getMember().getId()
                .equals(member.getId())) {

            throw new RuntimeException(
                    "Member package does not belong to current member"
            );
        }

        if (memberPackage.getStatus()
                != MemberPackageStatus.ACTIVE) {

            throw new RuntimeException(
                    "Member package is not active"
            );
        }

        LocalDate today = LocalDate.now();

        if (memberPackage.getStartDate().isAfter(today)
                || memberPackage.getEndDate().isBefore(today)) {

            throw new RuntimeException(
                    "Member package is not valid today"
            );
        }

        if (memberPackage.getSessionsRemaining() == null
                || memberPackage.getSessionsRemaining() <= 0) {

            throw new RuntimeException(
                    "Member package has no remaining sessions"
            );
        }
    }

    private void restoreMemberPackage(
            PTBooking booking
    ) {
        MemberPackage memberPackage = memberPackageRepository
                .findByIdForUpdate(booking.getMemberPackage().getId())
                .orElseThrow(() -> new RuntimeException("Member package not found"));

        memberPackage.setSessionsRemaining(
                memberPackage.getSessionsRemaining() + 1
        );

        memberPackageRepository.save(memberPackage);
    }

    private void releaseTimeSlot(
            PTBooking booking
    ) {
        TrainerTimeSlot slot =
                booking.getTrainerTimeSlot();

        slot.setStatus(TimeSlotStatus.AVAILABLE);

        trainerTimeSlotRepository.save(slot);
    }

    private void validateMember(User user) {

        if (user == null) {
            throw new RuntimeException(
                    "Current user not found"
            );
        }

        if (user.getRole() != UserRole.MEMBER) {
            throw new RuntimeException(
                    "Only MEMBER can perform this action"
            );
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new RuntimeException(
                    "Member account is not active"
            );
        }
    }

    private void validateTrainer(User user) {

        if (user == null) {
            throw new RuntimeException(
                    "Current user not found"
            );
        }

        if (user.getRole() != UserRole.TRAINER) {
            throw new RuntimeException(
                    "Only TRAINER can perform this action"
            );
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new RuntimeException(
                    "Trainer account is not active"
            );
        }
    }

    private void lockUsersInOrder(Long firstUserId, Long secondUserId) {
        if (firstUserId.equals(secondUserId)) {
            userRepository.findByIdForUpdate(firstUserId)
                    .orElseThrow(() -> new RuntimeException("User not found"));
            return;
        }
        Long lowerId = Math.min(firstUserId, secondUserId);
        Long higherId = Math.max(firstUserId, secondUserId);
        userRepository.findByIdForUpdate(lowerId)
                .orElseThrow(() -> new RuntimeException("User not found"));
        userRepository.findByIdForUpdate(higherId)
                .orElseThrow(() -> new RuntimeException("User not found"));
    }

    private void validateNoScheduleConflicts(
            Long memberId,
            Long trainerId,
            TrainerTimeSlot slot,
            Long excludePtBookingId
    ) {
        if (gymClassRepository.existsTrainerTimeOverlap(
                trainerId,
                slot.getStartTime(),
                slot.getEndTime(),
                ACTIVE_CLASS_STATUSES
        )) {
            throw new RuntimeException(
                    "Trainer already has a scheduled class at this time"
            );
        }

        if (ptBookingRepository.existsOverlappingActiveBooking(
                List.of(memberId),
                OCCUPIED_PT_BOOKING_STATUSES,
                excludePtBookingId,
                slot.getStartTime(),
                slot.getEndTime()
        )) {
            throw new RuntimeException(
                    "Member already has another personal training booking at this time"
            );
        }

        if (classBookingRepository.existsOverlappingActiveBooking(
                List.of(memberId),
                OCCUPIED_CLASS_BOOKING_STATUSES,
                ACTIVE_CLASS_STATUSES,
                null,
                slot.getStartTime(),
                slot.getEndTime()
        )) {
            throw new RuntimeException(
                    "Member already has a class booking at this time"
            );
        }
    }

    private PTBooking findBookingForUpdate(Long id) {
        if (id == null) {
            throw new RuntimeException("Booking ID is required");
        }

        Long timeSlotId = ptBookingRepository.findTimeSlotIdByBookingId(id)
                .orElseThrow(() -> new RuntimeException("PT booking not found"));
        trainerTimeSlotRepository.findByIdForUpdate(timeSlotId)
                .orElseThrow(() -> new RuntimeException("Trainer time slot not found"));
        PTBooking booking = findBookingById(id);
        if (!booking.getTrainerTimeSlot().getId().equals(timeSlotId)) {
            throw new RuntimeException("PT booking time slot has changed, please retry");
        }
        return booking;
    }

    private PTBooking findBookingById(Long id) {

        if (id == null) {
            throw new RuntimeException(
                    "Booking ID is required"
            );
        }

        return ptBookingRepository.findById(id)
                .orElseThrow(() ->
                        new RuntimeException(
                                "PT booking not found"
                        )
                );
    }

    private User getCurrentUser() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()) {

            throw new RuntimeException(
                    "User is not authenticated"
            );
        }

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new RuntimeException(
                                "Current user not found"
                        )
                );
    }

    private PTBookingResponseDTO mapToResponse(
            PTBooking booking
    ) {
        var builder = PTBookingResponseDTO.builder()
                .id(booking.getId())
                .sessionNote(booking.getSessionNote())
                .healthNote(booking.getHealthNote())
                .rejectReason(booking.getRejectReason())
                .cancellationReason(booking.getCancellationReason())
                .status(booking.getStatus())
                .attendanceStatus(
                        booking.getAttendanceStatus()
                )
                .bookedAt(booking.getBookedAt())
                .cancelledAt(booking.getCancelledAt());

        if (booking.getMember() != null) {
            builder.memberId(booking.getMember().getId())
                    .memberName(booking.getMember().getFullName())
                    .memberAvatarUrl(booking.getMember().getAvatarUrl())
                    .memberPhone(booking.getMember().getPhone())
                    .memberEmail(booking.getMember().getEmail());
        }

        if (booking.getTrainer() != null) {
            builder.trainerId(booking.getTrainer().getId())
                    .trainerName(booking.getTrainer().getFullName());
        }

        if (booking.getTrainerTimeSlot() != null) {
            builder.trainerTimeSlotId(booking.getTrainerTimeSlot().getId())
                    .timeSlotId(booking.getTrainerTimeSlot().getId())
                    .startTime(booking.getTrainerTimeSlot().getStartTime())
                    .endTime(booking.getTrainerTimeSlot().getEndTime());
        }

        if (booking.getMemberPackage() != null) {
            builder.memberPackageId(booking.getMemberPackage().getId());
        }

        return builder.build();
    }
}
