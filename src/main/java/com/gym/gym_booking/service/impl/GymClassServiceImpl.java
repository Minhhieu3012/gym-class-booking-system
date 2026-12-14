package com.gym.gym_booking.service.impl;

import com.gym.gym_booking.dto.gym_class.GymClassConflictDTO;
import com.gym.gym_booking.dto.gym_class.GymClassRequestDTO;
import com.gym.gym_booking.dto.gym_class.GymClassResponseDTO;
import com.gym.gym_booking.dto.gym_class.GymClassUpdateRequestDTO;
import com.gym.gym_booking.entity.ClassType;
import com.gym.gym_booking.entity.ClassBooking;
import com.gym.gym_booking.entity.GymClass;
import com.gym.gym_booking.entity.MemberPackage;
import com.gym.gym_booking.entity.PTBooking;
import com.gym.gym_booking.entity.Room;
import com.gym.gym_booking.entity.TrainerTimeSlot;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.AttendanceStatus;
import com.gym.gym_booking.enums.ClassBookingStatus;
import com.gym.gym_booking.enums.GymClassStatus;
import com.gym.gym_booking.enums.NotificationType;
import com.gym.gym_booking.enums.PTBookingStatus;
import com.gym.gym_booking.enums.RoomStatus;
import com.gym.gym_booking.enums.TimeSlotStatus;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.ClassBookingRepository;
import com.gym.gym_booking.repository.ClassTypeRepository;
import com.gym.gym_booking.repository.MemberPackageRepository;
import com.gym.gym_booking.repository.GymClassRepository;
import com.gym.gym_booking.repository.PTBookingRepository;
import com.gym.gym_booking.repository.RoomRepository;
import com.gym.gym_booking.repository.TrainerTimeSlotRepository;
import com.gym.gym_booking.repository.UserRepository;
import com.gym.gym_booking.service.GymClassService;
import com.gym.gym_booking.service.NotificationService;
import com.gym.gym_booking.specification.GymClassSpecification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
public class GymClassServiceImpl implements GymClassService {

    private static final List<GymClassStatus> ACTIVE_CLASS_STATUSES =
            List.of(GymClassStatus.SCHEDULED, GymClassStatus.FULL);
    private static final List<TimeSlotStatus> ACTIVE_SLOT_STATUSES =
            List.of(TimeSlotStatus.AVAILABLE, TimeSlotStatus.BOOKED);
    private static final List<PTBookingStatus> ACTIVE_PT_BOOKING_STATUSES =
            List.of(PTBookingStatus.PENDING, PTBookingStatus.CONFIRMED);
    private static final List<ClassBookingStatus> OCCUPIED_CLASS_BOOKING_STATUSES =
            List.of(ClassBookingStatus.CONFIRMED, ClassBookingStatus.COMPLETED);
    private static final List<PTBookingStatus> OCCUPIED_PT_BOOKING_STATUSES =
            List.of(PTBookingStatus.PENDING, PTBookingStatus.CONFIRMED, PTBookingStatus.COMPLETED);

    private final GymClassRepository gymClassRepository;
    private final ClassTypeRepository classTypeRepository;
    private final UserRepository userRepository;
    private final RoomRepository roomRepository;
    private final ClassBookingRepository classBookingRepository;
    private final MemberPackageRepository memberPackageRepository;
    private final TrainerTimeSlotRepository trainerTimeSlotRepository;
    private final PTBookingRepository ptBookingRepository;
    private final NotificationService notificationService;

    public GymClassServiceImpl(
            GymClassRepository gymClassRepository,
            ClassTypeRepository classTypeRepository,
            UserRepository userRepository,
            RoomRepository roomRepository,
            ClassBookingRepository classBookingRepository,
            MemberPackageRepository memberPackageRepository,
            TrainerTimeSlotRepository trainerTimeSlotRepository,
            PTBookingRepository ptBookingRepository,
            NotificationService notificationService
    ) {
        this.gymClassRepository = gymClassRepository;
        this.classTypeRepository = classTypeRepository;
        this.userRepository = userRepository;
        this.roomRepository = roomRepository;
        this.classBookingRepository = classBookingRepository;
        this.memberPackageRepository = memberPackageRepository;
        this.trainerTimeSlotRepository = trainerTimeSlotRepository;
        this.ptBookingRepository = ptBookingRepository;
        this.notificationService = notificationService;
    }

    
    // GET CURRENT USER
    

    private User getCurrentUser() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        String email = authentication.getName();

        return userRepository
                .findByEmail(email)
                .orElseThrow(() ->
                        new RuntimeException("User not found")
                );
    }


    
    // TO RESPONSE
    

    private GymClassResponseDTO toResponse(
            GymClass gymClass
    ) {

        return new GymClassResponseDTO(
                gymClass.getId(),
                gymClass.getTitle(),
                gymClass.getMaxCapacity(),
                gymClass.getCurrentCount(),
                gymClass.getStartTime(),
                gymClass.getEndTime(),
                gymClass.getStatus(),

                gymClass.getClassType().getId(),
                gymClass.getClassType().getName(),

                gymClass.getTrainer().getId(),
                gymClass.getTrainer().getFullName(),

                gymClass.getRoom().getId(),
                gymClass.getRoom().getName()
        );
    }


    
    // PUBLIC GET ALL
    

    @Override
    @Transactional(readOnly = true)
    public Page<GymClassResponseDTO> getClasses(
            Long classTypeId,
            Long trainerId,
            Long roomId,
            GymClassStatus status,
            LocalDateTime from,
            LocalDateTime to,
            String keyword,
            Pageable pageable
    ) {

        if (keyword != null) {
            keyword = keyword.trim();

            if (keyword.isEmpty()) {
                keyword = null;
            }
        }

        Specification<GymClass> specification =
                Specification.allOf(
                        GymClassSpecification.hasPublicStatus(),
                        GymClassSpecification.hasClassType(classTypeId),
                        GymClassSpecification.hasTrainer(trainerId),
                        GymClassSpecification.hasRoom(roomId),
                        GymClassSpecification.hasStatus(status),
                        GymClassSpecification.startTimeFrom(from),
                        GymClassSpecification.endTimeTo(to),
                        GymClassSpecification.titleContains(keyword)
                );

        return gymClassRepository
                .findAll(specification, pageable)
                .map(this::toResponse);
    }


    
    // PUBLIC GET BY ID


    @Override
    @Transactional(readOnly = true)
    public GymClassResponseDTO getClassById(Long id) {
        GymClass gymClass = gymClassRepository.findById(id)
                .orElseThrow(() ->
                        new RuntimeException("Class not found"));

        if (gymClass.getStatus() != GymClassStatus.SCHEDULED
                && gymClass.getStatus() != GymClassStatus.FULL) {
            throw new RuntimeException("Class not found");
        }

        return toResponse(gymClass);
    }


    
    // ADMIN GET ALL
    

    @Override
    @Transactional(readOnly = true)
    public Page<GymClassResponseDTO> getAllClassesForAdmin(
            Long classTypeId,
            Long trainerId,
            Long roomId,
            GymClassStatus status,
            LocalDateTime from,
            LocalDateTime to,
            String keyword,
            Pageable pageable
    ) {

        if (keyword != null) {
            keyword = keyword.trim();

            if (keyword.isEmpty()) {
                keyword = null;
            }
        }

        Specification<GymClass> specification =
                Specification.allOf(
                        GymClassSpecification.hasClassType(classTypeId),
                        GymClassSpecification.hasTrainer(trainerId),
                        GymClassSpecification.hasRoom(roomId),
                        GymClassSpecification.hasStatus(status),
                        GymClassSpecification.startTimeFrom(from),
                        GymClassSpecification.endTimeTo(to),
                        GymClassSpecification.titleContains(keyword)
                );

        return gymClassRepository
                .findAll(specification, pageable)
                .map(this::toResponse);
    }


    
    // ADMIN GET BY ID
    

    @Override
    @Transactional(readOnly = true)
    public GymClassResponseDTO getClassByIdForAdmin(
            Long id
    ) {

        GymClass gymClass =
                gymClassRepository
                        .findById(id)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Class not found"
                                )
                        );

        return toResponse(gymClass);
    }


    
    // CREATE
    

    @Override
    @Transactional
    public GymClassResponseDTO createClass(
            GymClassRequestDTO request
    ) {

        // Validate time

        if (!request.getStartTime()
                .isBefore(request.getEndTime())) {

            throw new RuntimeException(
                    "Start time must be before end time"
            );
        }

        if (!request.getStartTime()
                .isAfter(LocalDateTime.now())) {

            throw new RuntimeException(
                    "Class must be scheduled in the future"
            );
        }


        // Get ClassType
        ClassType classType =
                classTypeRepository
                        .findById(request.getClassTypeId())
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Class type not found"
                                )
                        );

        if (!Boolean.TRUE.equals(
                classType.getActive()
        )) {

            throw new RuntimeException(
                    "Class type is inactive"
            );
        }


        // Get Trainer
        User trainer =
                userRepository
                        .findById(request.getTrainerId())
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Trainer not found"
                                )
                        );

        if (trainer.getRole()
                != UserRole.TRAINER) {

            throw new RuntimeException(
                    "User is not a trainer"
            );
        }

        if (trainer.getStatus()
                != UserStatus.ACTIVE) {

            throw new RuntimeException(
                    "Trainer is not active"
            );
        }


        // Get Room
        Room room =
                roomRepository
                        .findById(request.getRoomId())
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Room not found"
                                )
                        );

        if (room.getStatus()
                != RoomStatus.ACTIVE) {

            throw new RuntimeException(
                    "Room is inactive"
            );
        }


        // Capacity
        if (request.getMaxCapacity()
                > room.getCapacity()) {

            throw new RuntimeException(
                    "Max capacity exceeds room capacity"
            );
        }


        lockScheduleResources(trainer.getId(), room.getId());

        // Trainer overlap
        boolean trainerOverlap =
                gymClassRepository
                        .existsTrainerTimeOverlap(
                                trainer.getId(),
                                request.getStartTime(),
                                request.getEndTime(),
                                ACTIVE_CLASS_STATUSES
                        );

        if (trainerOverlap) {

            throw new RuntimeException(
                    "Trainer already has another class at this time"
            );
        }

        if (trainerTimeSlotRepository.existsOverlappingSlot(
                trainer.getId(),
                request.getStartTime(),
                request.getEndTime()
        )) {
            throw new RuntimeException(
                    "Trainer already has a personal training slot at this time"
            );
        }


        // Room overlap
        boolean roomOverlap =
                gymClassRepository
                        .existsRoomTimeOverlap(
                                room.getId(),
                                request.getStartTime(),
                                request.getEndTime(),
                                ACTIVE_CLASS_STATUSES
                        );

        if (roomOverlap) {

            throw new RuntimeException(
                    "Room is already occupied at this time"
            );
        }


        // Current Admin
        User currentAdmin = getCurrentUser();

        if (currentAdmin.getRole()
                != UserRole.ADMIN) {

            throw new RuntimeException(
                    "Only admin can create gym class"
            );
        }


        // Create GymClass
        GymClass gymClass = new GymClass();

        gymClass.setTitle(
                request.getTitle().trim()
        );

        gymClass.setMaxCapacity(
                request.getMaxCapacity()
        );

        gymClass.setCurrentCount(0);

        gymClass.setStartTime(
                request.getStartTime()
        );

        gymClass.setEndTime(
                request.getEndTime()
        );

        gymClass.setStatus(
                GymClassStatus.SCHEDULED
        );

        gymClass.setClassType(classType);
        gymClass.setTrainer(trainer);
        gymClass.setRoom(room);
        gymClass.setCreatedBy(currentAdmin);

        GymClass saved =
                gymClassRepository.save(gymClass);

        return toResponse(saved);
    }


    
    // UPDATE
    

    @Override
    @Transactional
    public GymClassResponseDTO updateClass(
            Long id,
            GymClassUpdateRequestDTO request
    ) {

        GymClass gymClass =
                gymClassRepository
                        .findByIdForUpdate(id)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Class not found"
                                )
                        );

        if (gymClass.getStatus()
                == GymClassStatus.CANCELLED) {

            throw new RuntimeException(
                    "Cancelled class cannot be updated"
            );
        }

        if (gymClass.getStatus()
                == GymClassStatus.COMPLETED) {

            throw new RuntimeException(
                    "Completed class cannot be updated"
            );
        }


        // Current values
        ClassType classType =
                gymClass.getClassType();

        User trainer =
                gymClass.getTrainer();

        Room room =
                gymClass.getRoom();

        String title =
                gymClass.getTitle();

        Integer maxCapacity =
                gymClass.getMaxCapacity();

        LocalDateTime startTime =
                gymClass.getStartTime();

        LocalDateTime endTime =
                gymClass.getEndTime();


        // Class type
        if (request.getClassTypeId() != null) {

            classType =
                    classTypeRepository
                            .findById(
                                    request.getClassTypeId()
                            )
                            .orElseThrow(() ->
                                    new RuntimeException(
                                            "Class type not found"
                                    )
                            );

            if (!Boolean.TRUE.equals(
                    classType.getActive()
            )) {

                throw new RuntimeException(
                        "Class type is inactive"
                );
            }
        }


        // Trainer
        if (request.getTrainerId() != null) {

            trainer =
                    userRepository
                            .findById(
                                    request.getTrainerId()
                            )
                            .orElseThrow(() ->
                                    new RuntimeException(
                                            "Trainer not found"
                                    )
                            );

            if (trainer.getRole()
                    != UserRole.TRAINER) {

                throw new RuntimeException(
                        "User is not a trainer"
                );
            }

            if (trainer.getStatus()
                    != UserStatus.ACTIVE) {

                throw new RuntimeException(
                        "Trainer is not active"
                );
            }
        }


        // Room
        if (request.getRoomId() != null) {

            room =
                    roomRepository
                            .findById(
                                    request.getRoomId()
                            )
                            .orElseThrow(() ->
                                    new RuntimeException(
                                            "Room not found"
                                    )
                            );

            if (room.getStatus()
                    != RoomStatus.ACTIVE) {

                throw new RuntimeException(
                        "Room is inactive"
                );
            }
        }


        // Title
        if (request.getTitle() != null) {

            String newTitle =
                    request.getTitle().trim();

            if (newTitle.isEmpty()) {

                throw new RuntimeException(
                        "Title cannot be empty"
                );
            }

            title = newTitle;
        }


        // Capacity
        if (request.getMaxCapacity() != null) {

            maxCapacity =
                    request.getMaxCapacity();
        }

        if (maxCapacity < gymClass.getCurrentCount()) {

            throw new RuntimeException(
                    "Max capacity cannot be less than current bookings"
            );
        }

        if (maxCapacity > room.getCapacity()) {

            throw new RuntimeException(
                    "Max capacity exceeds room capacity"
            );
        }


        // Time
        if (request.getStartTime() != null) {

            startTime =
                    request.getStartTime();
        }

        if (request.getEndTime() != null) {

            endTime =
                    request.getEndTime();
        }

        if (!startTime.isBefore(endTime)) {

            throw new RuntimeException(
                    "Start time must be before end time"
            );
        }

        if (!startTime.isAfter(LocalDateTime.now())) {

            throw new RuntimeException(
                    "Class must be scheduled in the future"
            );
        }

        boolean timeChanged =
                !startTime.equals(gymClass.getStartTime())
                        || !endTime.equals(gymClass.getEndTime());

        List<Long> enrolledMemberIds = timeChanged
                ? classBookingRepository.findDistinctMemberIdsByGymClassIdAndStatus(
                        id,
                        ClassBookingStatus.CONFIRMED
                )
                : List.of();

        lockScheduleResources(trainer.getId(), enrolledMemberIds, room.getId());

        // Trainer overlap
        boolean trainerOverlap =
                gymClassRepository
                        .existsTrainerTimeOverlapForUpdate(
                                trainer.getId(),
                                id,
                                startTime,
                                endTime,
                                ACTIVE_CLASS_STATUSES
                        );

        if (trainerOverlap) {

            throw new RuntimeException(
                    "Trainer already has another class at this time"
            );
        }

        if (trainerTimeSlotRepository.existsOverlappingSlot(
                trainer.getId(),
                startTime,
                endTime
        )) {
            throw new RuntimeException(
                    "Trainer already has a personal training slot at this time"
            );
        }


        // Check room overlap
        boolean roomOverlap =
                gymClassRepository
                        .existsRoomTimeOverlapForUpdate(
                                room.getId(),
                                id,
                                startTime,
                                endTime,
                                ACTIVE_CLASS_STATUSES
                        );

        if (roomOverlap) {

            throw new RuntimeException(
                    "Room is already occupied at this time"
            );
        }

        if (timeChanged && !enrolledMemberIds.isEmpty()) {
            boolean memberClassOverlap = classBookingRepository.existsOverlappingActiveBooking(
                    enrolledMemberIds,
                    OCCUPIED_CLASS_BOOKING_STATUSES,
                    ACTIVE_CLASS_STATUSES,
                    id,
                    startTime,
                    endTime
            );
            boolean memberPtOverlap = ptBookingRepository.existsOverlappingActiveBooking(
                    enrolledMemberIds,
                    OCCUPIED_PT_BOOKING_STATUSES,
                    null,
                    startTime,
                    endTime
            );
            if (memberClassOverlap || memberPtOverlap) {
                throw new RuntimeException(
                        "Rescheduling conflicts with an enrolled member's existing booking"
                );
            }
        }


        // Apply changes
        gymClass.setClassType(classType);
        gymClass.setTrainer(trainer);
        gymClass.setRoom(room);
        gymClass.setTitle(title);
        gymClass.setMaxCapacity(maxCapacity);
        gymClass.setStartTime(startTime);
        gymClass.setEndTime(endTime);

        // Update status according to capacity
        if (gymClass.getCurrentCount()
                >= gymClass.getMaxCapacity()) {

            gymClass.setStatus(
                    GymClassStatus.FULL
            );

        } else {

            gymClass.setStatus(
                    GymClassStatus.SCHEDULED
            );
        }

        GymClass saved =
                gymClassRepository.save(gymClass);

        return toResponse(saved);
    }


    
    @Override
    @Transactional(readOnly = true)
    public List<GymClassConflictDTO> getScheduleConflicts() {
        var conflicts = new ArrayList<GymClassConflictDTO>();

        // 1. Class vs Class (ROOM_OVERLAP and TRAINER_OVERLAP)
        for (Object[] pair : gymClassRepository.findScheduleConflicts(ACTIVE_CLASS_STATUSES)) {
            GymClass first = (GymClass) pair[0];
            GymClass second = (GymClass) pair[1];
            String period = overlapPeriod(first.getStartTime(), first.getEndTime(),
                    second.getStartTime(), second.getEndTime());
            if (first.getRoom().getId().equals(second.getRoom().getId())) {
                conflicts.add(new GymClassConflictDTO("ROOM_OVERLAP",
                        first.getRoom().getId(), first.getRoom().getName(), null, null, first.getId(), second.getId(), period));
            }
            if (first.getTrainer().getId().equals(second.getTrainer().getId())) {
                conflicts.add(new GymClassConflictDTO("TRAINER_OVERLAP",
                        null, null, first.getTrainer().getId(), first.getTrainer().getFullName(), first.getId(), second.getId(), period));
            }
        }

        // 2. Trainer cross-type: active GymClass vs active TrainerTimeSlot (TRAINER_PT_OVERLAP)
        List<Object[]> trainerPtPairs = gymClassRepository.findTrainerPtScheduleConflicts(
                ACTIVE_CLASS_STATUSES, ACTIVE_SLOT_STATUSES);
        if (!trainerPtPairs.isEmpty()) {
            Set<Long> slotIds = new TreeSet<>();
            for (Object[] pair : trainerPtPairs) {
                slotIds.add(((TrainerTimeSlot) pair[1]).getId());
            }
            Map<Long, Long> activePtBookingBySlotId = new HashMap<>();
            for (PTBooking ptBooking : ptBookingRepository.findByTrainerTimeSlotIdInAndStatusIn(
                    slotIds, ACTIVE_PT_BOOKING_STATUSES)) {
                activePtBookingBySlotId.putIfAbsent(ptBooking.getTrainerTimeSlot().getId(), ptBooking.getId());
            }
            for (Object[] pair : trainerPtPairs) {
                GymClass gymClass = (GymClass) pair[0];
                TrainerTimeSlot slot = (TrainerTimeSlot) pair[1];
                String period = overlapPeriod(gymClass.getStartTime(), gymClass.getEndTime(),
                        slot.getStartTime(), slot.getEndTime());
                conflicts.add(new GymClassConflictDTO(
                        "TRAINER_PT_OVERLAP",
                        null,
                        null,
                        gymClass.getTrainer().getId(),
                        gymClass.getTrainer().getFullName(),
                        gymClass.getId(),
                        null,
                        period,
                        slot.getId(),
                        activePtBookingBySlotId.get(slot.getId()),
                        null,
                        null,
                        null
                ));
            }
        }

        // 3. Member cross-type: ClassBooking vs PTBooking (MEMBER_OVERLAP)
        for (Object[] pair : classBookingRepository.findMemberClassPtScheduleConflicts(
                ClassBookingStatus.CONFIRMED, ACTIVE_CLASS_STATUSES, ACTIVE_PT_BOOKING_STATUSES)) {
            ClassBooking classBooking = (ClassBooking) pair[0];
            PTBooking ptBooking = (PTBooking) pair[1];
            String period = overlapPeriod(
                    classBooking.getGymClass().getStartTime(), classBooking.getGymClass().getEndTime(),
                    ptBooking.getTrainerTimeSlot().getStartTime(), ptBooking.getTrainerTimeSlot().getEndTime());
            conflicts.add(new GymClassConflictDTO(
                    "MEMBER_OVERLAP",
                    null,
                    null,
                    null,
                    null,
                    classBooking.getGymClass().getId(),
                    null,
                    period,
                    ptBooking.getTrainerTimeSlot().getId(),
                    ptBooking.getId(),
                    null,
                    classBooking.getMember().getId(),
                    classBooking.getMember().getFullName()
            ));
        }

        // 4. Member same-type: ClassBooking vs ClassBooking (MEMBER_OVERLAP)
        for (Object[] pair : classBookingRepository.findMemberClassScheduleConflicts(
                ClassBookingStatus.CONFIRMED, ACTIVE_CLASS_STATUSES)) {
            ClassBooking first = (ClassBooking) pair[0];
            ClassBooking second = (ClassBooking) pair[1];
            String period = overlapPeriod(
                    first.getGymClass().getStartTime(), first.getGymClass().getEndTime(),
                    second.getGymClass().getStartTime(), second.getGymClass().getEndTime());
            conflicts.add(new GymClassConflictDTO(
                    "MEMBER_OVERLAP",
                    null,
                    null,
                    null,
                    null,
                    first.getGymClass().getId(),
                    second.getGymClass().getId(),
                    period,
                    null,
                    null,
                    null,
                    first.getMember().getId(),
                    first.getMember().getFullName()
            ));
        }

        // 5. Member same-type: PTBooking vs PTBooking (MEMBER_OVERLAP)
        for (Object[] pair : ptBookingRepository.findMemberPtScheduleConflicts(ACTIVE_PT_BOOKING_STATUSES)) {
            PTBooking first = (PTBooking) pair[0];
            PTBooking second = (PTBooking) pair[1];
            String period = overlapPeriod(
                    first.getTrainerTimeSlot().getStartTime(), first.getTrainerTimeSlot().getEndTime(),
                    second.getTrainerTimeSlot().getStartTime(), second.getTrainerTimeSlot().getEndTime());
            conflicts.add(new GymClassConflictDTO(
                    "MEMBER_OVERLAP",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    period,
                    first.getTrainerTimeSlot().getId(),
                    first.getId(),
                    second.getId(),
                    first.getMember().getId(),
                    first.getMember().getFullName()
            ));
        }

        return conflicts;
    }

    private String overlapPeriod(
            LocalDateTime firstStart,
            LocalDateTime firstEnd,
            LocalDateTime secondStart,
            LocalDateTime secondEnd
    ) {
        LocalDateTime start = firstStart.isAfter(secondStart) ? firstStart : secondStart;
        LocalDateTime end = firstEnd.isBefore(secondEnd) ? firstEnd : secondEnd;
        return start + " - " + end;
    }

    private void lockScheduleResources(Long trainerId, Long roomId) {
        lockScheduleResources(trainerId, List.of(), roomId);
    }

    private void lockScheduleResources(Long trainerId, Collection<Long> memberIds, Long roomId) {
        // Lock users in ascending ID order (Level 2), then room (Level 3).
        Set<Long> userIdsToLock = new TreeSet<>();
        userIdsToLock.add(trainerId);
        if (memberIds != null) {
            userIdsToLock.addAll(memberIds);
        }
        for (Long userId : userIdsToLock) {
            userRepository.findByIdForUpdate(userId)
                    .orElseThrow(() -> new RuntimeException(
                            userId.equals(trainerId) ? "Trainer not found" : "User not found"
                    ));
        }
        roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new RuntimeException("Room not found"));
    }

    @Override
    @Transactional
    public GymClassResponseDTO cancelClass(Long id, String reason) {
        GymClass gymClass = gymClassRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new RuntimeException("Class not found"));
        if (gymClass.getStatus() == GymClassStatus.COMPLETED) {
            throw new RuntimeException("Completed class cannot be cancelled");
        }

        gymClass.setStatus(GymClassStatus.CANCELLED);
        cancelOutstandingBookings(gymClass, reason);
        return toResponse(gymClass);
    }

    private void cancelOutstandingBookings(GymClass gymClass, String reason) {
        var bookings = classBookingRepository.findByGymClassIdAndStatusOrderByMemberPackageIdAscIdAsc(
                gymClass.getId(), ClassBookingStatus.CONFIRMED);
        LocalDateTime cancelledAt = LocalDateTime.now();
        String cancellationReason = reason == null || reason.isBlank() ? "Lớp tập đã bị hủy" : reason.strip();

        // The class is already locked. Lock shared packages in ID order across class cancellations.
        for (ClassBooking booking : bookings) {
            MemberPackage memberPackage = memberPackageRepository.findByIdForUpdate(booking.getMemberPackage().getId())
                    .orElseThrow(() -> new RuntimeException("Member package not found"));
            memberPackage.setSessionsRemaining(memberPackage.getSessionsRemaining() + 1);
            booking.setStatus(ClassBookingStatus.CANCELLED);
            booking.setAttendanceStatus(AttendanceStatus.NOT_MARKED);
            booking.setCancelledAt(cancelledAt);
            booking.setCancellationReason(cancellationReason);
            notificationService.createNotification(booking.getMember(),
                    "Lớp " + gymClass.getTitle() + " đã bị hủy. Một buổi tập đã được hoàn lại.",
                    NotificationType.BOOKING_CANCELLED);
        }

        gymClass.setCurrentCount(Math.toIntExact(classBookingRepository.countByGymClassIdAndStatusNot(
                gymClass.getId(), ClassBookingStatus.CANCELLED)));
    }

    // RESTORE
    @Override
    @Transactional
    public GymClassResponseDTO restoreClass(
            Long id
    ) {

        GymClass gymClass =
                gymClassRepository
                        .findByIdForUpdate(id)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Class not found"
                                )
                        );


        // Must be CANCELLED
        if (gymClass.getStatus()
                != GymClassStatus.CANCELLED) {

            throw new RuntimeException(
                    "Only cancelled class can be restored"
            );
        }


        // Class must still be in the future
        if (!gymClass.getStartTime()
                .isAfter(LocalDateTime.now())) {

            throw new RuntimeException(
                    "Cannot restore a class that has already started"
            );
        }


        // Check Trainer
        User trainer =
                gymClass.getTrainer();

        if (trainer.getRole()
                != UserRole.TRAINER) {

            throw new RuntimeException(
                    "User is not a trainer"
            );
        }

        if (trainer.getStatus()
                != UserStatus.ACTIVE) {

            throw new RuntimeException(
                    "Trainer is not active"
            );
        }


        // Check Room
        Room room =
                gymClass.getRoom();

        if (room.getStatus()
                != RoomStatus.ACTIVE) {

            throw new RuntimeException(
                    "Room is inactive"
            );
        }


        // Check ClassType
        ClassType classType =
                gymClass.getClassType();

        if (!Boolean.TRUE.equals(
                classType.getActive()
        )) {

            throw new RuntimeException(
                    "Class type is inactive"
            );
        }


        lockScheduleResources(trainer.getId(), room.getId());

        // Trainer overlap
        boolean trainerOverlap =
                gymClassRepository
                        .existsTrainerTimeOverlapForUpdate(
                                trainer.getId(),
                                gymClass.getId(),
                                gymClass.getStartTime(),
                                gymClass.getEndTime(),
                                ACTIVE_CLASS_STATUSES
                        );

        if (trainerOverlap) {

            throw new RuntimeException(
                    "Trainer already has another class at this time"
            );
        }

        if (trainerTimeSlotRepository.existsOverlappingSlot(
                trainer.getId(),
                gymClass.getStartTime(),
                gymClass.getEndTime()
        )) {
            throw new RuntimeException(
                    "Trainer already has a personal training slot at this time"
            );
        }


        // Check Room overlap
        boolean roomOverlap =
                gymClassRepository
                        .existsRoomTimeOverlapForUpdate(
                                room.getId(),
                                gymClass.getId(),
                                gymClass.getStartTime(),
                                gymClass.getEndTime(),
                                ACTIVE_CLASS_STATUSES
                        );

        if (roomOverlap) {

            throw new RuntimeException(
                    "Room is already occupied at this time"
            );
        }


        // Classes cancelled by an older release may still have outstanding bookings.
        cancelOutstandingBookings(gymClass, null);

        // Restore status according to capacity
        if (gymClass.getCurrentCount()
                >= gymClass.getMaxCapacity()) {

            gymClass.setStatus(
                    GymClassStatus.FULL
            );

        } else {

            gymClass.setStatus(
                    GymClassStatus.SCHEDULED
            );
        }


        GymClass saved =
                gymClassRepository.save(gymClass);

        return toResponse(saved);
    }
}
