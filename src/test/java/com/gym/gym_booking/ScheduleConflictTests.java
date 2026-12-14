package com.gym.gym_booking;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ScheduleConflictTests {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private final String fixture = "conflict-qa-" + UUID.randomUUID();
    private Actor admin;
    private Actor trainer;
    private Actor otherTrainer;
    private Actor member;
    private Actor otherMember;
    private long classTypeId;
    private long roomId;
    private long otherRoomId;
    private long memberPackageId;
    private long otherMemberPackageId;
    private LocalDateTime baseTime;

    @BeforeEach
    void setUp() {
        admin = actor("admin", "ADMIN");
        trainer = actor("trainer", "TRAINER");
        otherTrainer = actor("other-trainer", "TRAINER");
        member = actor("member", "MEMBER");
        otherMember = actor("other-member", "MEMBER");

        classTypeId = insert("INSERT INTO class_types(name, is_active) VALUES (?, true) RETURNING id", fixture);
        roomId = insert("INSERT INTO rooms(name, capacity, status) VALUES (?, 20, 'ACTIVE') RETURNING id", fixture + "-r1");
        otherRoomId = insert("INSERT INTO rooms(name, capacity, status) VALUES (?, 20, 'ACTIVE') RETURNING id", fixture + "-r2");

        long planId = insert("""
                INSERT INTO packages(name, price, duration_days, session_count, is_active)
                VALUES (?, 100, 30, 10, true) RETURNING id
                """, fixture);
        memberPackageId = enrollment(member, planId);
        otherMemberPackageId = enrollment(otherMember, planId);
        baseTime = LocalDateTime.now().plusDays(10).withHour(10).withMinute(0).withSecond(0).withNano(0);
    }

    // =========================================================
    // 1. TRAINER CROSS-TYPE CONFLICTS: GYM CLASS <-> PT SLOT
    // =========================================================

    @Test
    void createClassRejectsOverlapWithTrainerAvailableOrBookedPtSlotAndAllowsAdjacentAndInactive() throws Exception {
        insertSlot(trainer, baseTime, baseTime.plusHours(1), "AVAILABLE");
        insertSlot(trainer, baseTime.plusHours(2), baseTime.plusHours(3), "BOOKED");
        insertSlot(trainer, baseTime.plusHours(4), baseTime.plusHours(5), "INACTIVE");

        // Overlaps AVAILABLE slot
        send(post("/admin/classes"), admin, createClassJson(trainer.id(), roomId, baseTime.plusMinutes(30), baseTime.plusMinutes(90)))
                .andExpect(status().isBadRequest());

        // Overlaps BOOKED slot
        send(post("/admin/classes"), admin, createClassJson(trainer.id(), roomId, baseTime.plusHours(2).plusMinutes(15), baseTime.plusHours(3).plusMinutes(15)))
                .andExpect(status().isBadRequest());

        // Adjacent to AVAILABLE slot (11:00 - 12:00) -> allowed
        send(post("/admin/classes"), admin, createClassJson(trainer.id(), roomId, baseTime.plusHours(1), baseTime.plusHours(2)))
                .andExpect(status().isCreated());

        // Overlaps INACTIVE slot (14:00 - 15:00) -> allowed
        send(post("/admin/classes"), admin, createClassJson(trainer.id(), roomId, baseTime.plusHours(4), baseTime.plusHours(5)))
                .andExpect(status().isCreated());
    }

    @Test
    void updateClassAndRestoreClassRejectOverlapWithTrainerPtSlot() throws Exception {
        long gymClassId = insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "SCHEDULED");
        insertSlot(trainer, baseTime.plusHours(2), baseTime.plusHours(3), "AVAILABLE");

        // Moving class onto trainer's active PT slot fails
        send(patch("/admin/classes/{id}", gymClassId), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(2).plusMinutes(15)), ISO.format(baseTime.plusHours(3).plusMinutes(15))))
                .andExpect(status().isBadRequest());

        // Restoring a cancelled class that overlaps a trainer's active PT slot fails
        long cancelledClassId = insertClass(trainer, otherRoomId, baseTime.plusHours(2), baseTime.plusHours(3), "CANCELLED");
        send(patch("/admin/classes/{id}/restore", cancelledClassId), admin, null)
                .andExpect(status().isBadRequest());
    }

    @Test
    void trainerTimeSlotCreateUpdateActivateRejectOverlapWithActiveGymClassAndAllowAdjacentAndCancelled() throws Exception {
        insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "SCHEDULED");
        insertClass(trainer, otherRoomId, baseTime.plusHours(3), baseTime.plusHours(4), "CANCELLED");

        // Create overlapping SCHEDULED class -> rejected
        send(post("/trainers/time-slots"), trainer, slotJson(baseTime.plusMinutes(30), baseTime.plusMinutes(90)))
                .andExpect(status().isBadRequest());

        // Create adjacent to SCHEDULED class (11:00 - 12:00) -> allowed
        send(post("/trainers/time-slots"), trainer, slotJson(baseTime.plusHours(1), baseTime.plusHours(2)))
                .andExpect(status().isCreated());

        // Create overlapping CANCELLED class (13:00 - 14:00) -> allowed
        send(post("/trainers/time-slots"), trainer, slotJson(baseTime.plusHours(3), baseTime.plusHours(4)))
                .andExpect(status().isCreated());

        // Update existing AVAILABLE slot to overlap SCHEDULED class -> rejected
        long movableSlotId = insertSlot(trainer, baseTime.plusHours(5), baseTime.plusHours(6), "AVAILABLE");
        send(patch("/trainers/time-slots/{id}", movableSlotId), trainer, slotJson(baseTime.plusMinutes(15), baseTime.plusMinutes(75)))
                .andExpect(status().isBadRequest());

        // Activate INACTIVE slot overlapping SCHEDULED class -> rejected
        long inactiveSlotId = insertSlot(trainer, baseTime, baseTime.plusHours(1), "INACTIVE");
        send(patch("/trainers/time-slots/{id}/activate", inactiveSlotId), trainer, null)
                .andExpect(status().isBadRequest());
    }

    // =========================================================
    // 2. CLASS RESCHEDULE MEMBER CONFLICTS
    // =========================================================

    @Test
    void updateClassRejectsRescheduleWhenEnrolledMemberHasOverlappingClassOrPtBooking() throws Exception {
        long targetClassId = insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "SCHEDULED");
        insertClassBooking(member, memberPackageId, targetClassId, "CONFIRMED");

        // Enrolled member has another CONFIRMED class booking at baseTime + 2h..3h
        long otherClassId = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(2), baseTime.plusHours(3), "SCHEDULED");
        insertClassBooking(member, memberPackageId, otherClassId, "CONFIRMED");

        // Enrolled member has a PENDING PT booking at baseTime + 4h..5h
        long ptSlotId = insertSlot(otherTrainer, baseTime.plusHours(4), baseTime.plusHours(5), "BOOKED");
        insertPtBooking(member, otherTrainer, ptSlotId, memberPackageId, "PENDING");

        // Enrolled member has a CANCELLED PT booking at baseTime + 6h..7h (should NOT block)
        long cancelledPtSlotId = insertSlot(otherTrainer, baseTime.plusHours(6), baseTime.plusHours(7), "AVAILABLE");
        insertPtBooking(member, otherTrainer, cancelledPtSlotId, memberPackageId, "CANCELLED");

        // Reschedule onto member's other class -> rejected
        send(patch("/admin/classes/{id}", targetClassId), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(2).plusMinutes(15)), ISO.format(baseTime.plusHours(3).plusMinutes(15))))
                .andExpect(status().isBadRequest());

        // Reschedule onto member's PENDING PT booking -> rejected
        send(patch("/admin/classes/{id}", targetClassId), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(4).plusMinutes(15)), ISO.format(baseTime.plusHours(5).plusMinutes(15))))
                .andExpect(status().isBadRequest());

        // Reschedule adjacent to member's class (baseTime + 3h..4h) -> allowed
        send(patch("/admin/classes/{id}", targetClassId), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(3)), ISO.format(baseTime.plusHours(4))))
                .andExpect(status().isOk());

        // Reschedule onto member's CANCELLED PT booking (baseTime + 6h..7h) -> allowed
        send(patch("/admin/classes/{id}", targetClassId), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(6)), ISO.format(baseTime.plusHours(7))))
                .andExpect(status().isOk());
    }

    // =========================================================
    // 3. MEMBER CONFLICTS: CLASS BOOKING & PT BOOKING
    // =========================================================

    @Test
    void classBookingRejectsOverlappingClassOrPtBookingAndAllowsAdjacentAndCancelled() throws Exception {
        long existingClassId = insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "SCHEDULED");
        insertClassBooking(member, memberPackageId, existingClassId, "CONFIRMED");

        long overlappingClassId = insertClass(otherTrainer, otherRoomId, baseTime.plusMinutes(30), baseTime.plusMinutes(90), "SCHEDULED");
        long adjacentClassId = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(1), baseTime.plusHours(2), "SCHEDULED");

        // Same-type class overlap -> rejected
        send(post("/class-bookings"), member, "{\"gymClassId\":%d,\"memberPackageId\":%d}".formatted(overlappingClassId, memberPackageId))
                .andExpect(status().isBadRequest());

        // Adjacent class -> allowed
        send(post("/class-bookings"), member, "{\"gymClassId\":%d,\"memberPackageId\":%d}".formatted(adjacentClassId, memberPackageId))
                .andExpect(status().isCreated());

        // Member has PENDING PT booking at baseTime + 3h..4h -> booking overlapping class rejected
        long pendingPtSlot = insertSlot(trainer, baseTime.plusHours(3), baseTime.plusHours(4), "BOOKED");
        insertPtBooking(member, trainer, pendingPtSlot, memberPackageId, "PENDING");
        long classDuringPendingPt = insertClass(otherTrainer, roomId, baseTime.plusHours(3).plusMinutes(15), baseTime.plusHours(4).plusMinutes(15), "SCHEDULED");

        send(post("/class-bookings"), member, "{\"gymClassId\":%d,\"memberPackageId\":%d}".formatted(classDuringPendingPt, memberPackageId))
                .andExpect(status().isBadRequest());

        // Member has CONFIRMED PT booking at baseTime + 5h..6h -> booking overlapping class rejected
        long confirmedPtSlot = insertSlot(trainer, baseTime.plusHours(5), baseTime.plusHours(6), "BOOKED");
        insertPtBooking(member, trainer, confirmedPtSlot, memberPackageId, "CONFIRMED");
        long classDuringConfirmedPt = insertClass(otherTrainer, roomId, baseTime.plusHours(5), baseTime.plusHours(6), "SCHEDULED");

        send(post("/class-bookings"), member, "{\"gymClassId\":%d,\"memberPackageId\":%d}".formatted(classDuringConfirmedPt, memberPackageId))
                .andExpect(status().isBadRequest());

        // Member has REJECTED PT booking at baseTime + 7h..8h -> booking class allowed
        long rejectedPtSlot = insertSlot(trainer, baseTime.plusHours(7), baseTime.plusHours(8), "AVAILABLE");
        insertPtBooking(member, trainer, rejectedPtSlot, memberPackageId, "REJECTED");
        long classDuringRejectedPt = insertClass(otherTrainer, roomId, baseTime.plusHours(7), baseTime.plusHours(8), "SCHEDULED");

        send(post("/class-bookings"), member, "{\"gymClassId\":%d,\"memberPackageId\":%d}".formatted(classDuringRejectedPt, memberPackageId))
                .andExpect(status().isCreated());
    }

    @Test
    void ptBookingCreateRejectsMemberAndTrainerOverlapsAndAllowsAdjacentAndCancelled() throws Exception {
        // Member has CONFIRMED class at baseTime..baseTime+1h
        long memberClassId = insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "SCHEDULED");
        insertClassBooking(member, memberPackageId, memberClassId, "CONFIRMED");

        // PT slot with OTHER trainer overlapping member's class -> rejected
        long slotOverlappingMemberClass = insertSlot(otherTrainer, baseTime.plusMinutes(30), baseTime.plusMinutes(90), "AVAILABLE");
        send(post("/pt-bookings"), member, ptBookingJson(slotOverlappingMemberClass, memberPackageId))
                .andExpect(status().isBadRequest());

        // Adjacent PT slot (baseTime+1h..baseTime+2h) -> allowed
        long adjacentPtSlot = insertSlot(otherTrainer, baseTime.plusHours(1), baseTime.plusHours(2), "AVAILABLE");
        send(post("/pt-bookings"), member, ptBookingJson(adjacentPtSlot, memberPackageId))
                .andExpect(status().isCreated());

        // Overlapping PT slot with FIRST trainer at baseTime+1h30..2h30 -> rejected (member already has PENDING PT booking)
        long overlappingPtSlot = insertSlot(trainer, baseTime.plusHours(1).plusMinutes(30), baseTime.plusHours(2).plusMinutes(30), "AVAILABLE");
        send(post("/pt-bookings"), member, ptBookingJson(overlappingPtSlot, memberPackageId))
                .andExpect(status().isBadRequest());

        // Defense-in-depth: trainer has DB-inserted active class overlapping AVAILABLE slot at baseTime+4h..5h -> rejected
        insertClass(trainer, roomId, baseTime.plusHours(4), baseTime.plusHours(5), "SCHEDULED");
        long conflictingTrainerSlot = insertSlot(trainer, baseTime.plusHours(4), baseTime.plusHours(5), "AVAILABLE");
        send(post("/pt-bookings"), otherMember, ptBookingJson(conflictingTrainerSlot, otherMemberPackageId))
                .andExpect(status().isBadRequest());

        // Cancelled class at baseTime+6h..7h does NOT block PT booking
        insertClass(trainer, roomId, baseTime.plusHours(6), baseTime.plusHours(7), "CANCELLED");
        long slotDuringCancelledClass = insertSlot(trainer, baseTime.plusHours(6), baseTime.plusHours(7), "AVAILABLE");
        send(post("/pt-bookings"), otherMember, ptBookingJson(slotDuringCancelledClass, otherMemberPackageId))
                .andExpect(status().isCreated());
    }

    @Test
    void ptBookingApproveEnforcesDefenseInDepthForTrainerAndMemberConflictsAndAllowsCleanApproval() throws Exception {
        // Case 1: Trainer has DB-inserted active class overlapping PENDING PT booking -> approve rejected
        long slot1 = insertSlot(trainer, baseTime, baseTime.plusHours(1), "BOOKED");
        long pt1 = insertPtBooking(member, trainer, slot1, memberPackageId, "PENDING");
        insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "SCHEDULED");

        send(patch("/pt-bookings/{id}/approve", pt1), trainer, null)
                .andExpect(status().isBadRequest());

        // Case 2: Member has DB-inserted CONFIRMED class booking overlapping PENDING PT booking -> approve rejected
        long slot2 = insertSlot(trainer, baseTime.plusHours(2), baseTime.plusHours(3), "BOOKED");
        long pt2 = insertPtBooking(member, trainer, slot2, memberPackageId, "PENDING");
        long otherClass = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(2).plusMinutes(15), baseTime.plusHours(3).plusMinutes(15), "SCHEDULED");
        insertClassBooking(member, memberPackageId, otherClass, "CONFIRMED");

        send(patch("/pt-bookings/{id}/approve", pt2), trainer, null)
                .andExpect(status().isBadRequest());

        // Case 3: Member has another DB-inserted active PT booking overlapping PENDING PT booking -> approve rejected
        long slot3a = insertSlot(trainer, baseTime.plusHours(4), baseTime.plusHours(5), "BOOKED");
        long pt3a = insertPtBooking(member, trainer, slot3a, memberPackageId, "PENDING");
        long slot3b = insertSlot(otherTrainer, baseTime.plusHours(4).plusMinutes(30), baseTime.plusHours(5).plusMinutes(30), "BOOKED");
        insertPtBooking(member, otherTrainer, slot3b, memberPackageId, "CONFIRMED");

        send(patch("/pt-bookings/{id}/approve", pt3a), trainer, null)
                .andExpect(status().isBadRequest());

        // Case 4: Clean PENDING PT booking with no conflicts -> approve succeeds (does not self-conflict)
        long cleanSlot = insertSlot(trainer, baseTime.plusHours(6), baseTime.plusHours(7), "BOOKED");
        long cleanPt = insertPtBooking(otherMember, trainer, cleanSlot, otherMemberPackageId, "PENDING");

        send(patch("/pt-bookings/{id}/approve", cleanPt), trainer, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    // =========================================================
    // 4. ADMIN CONFLICT DETECTION API
    // =========================================================

    @Test
    void adminConflictsApiDetectsTrainerPtAndMemberOverlapsAndIgnoresAdjacentAndInactive() throws Exception {
        // A. TRAINER_PT_OVERLAP with AVAILABLE slot (no ptBookingId)
        long trainerClass1 = insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "SCHEDULED");
        long availOverlapSlot = insertSlot(trainer, baseTime.plusMinutes(30), baseTime.plusMinutes(90), "AVAILABLE");
        // Adjacent slot (should be ignored)
        insertSlot(trainer, baseTime.plusHours(1), baseTime.plusHours(2), "AVAILABLE");
        // Inactive slot (should be ignored)
        insertSlot(trainer, baseTime, baseTime.plusHours(1), "INACTIVE");

        // B. TRAINER_PT_OVERLAP with BOOKED slot + CONFIRMED PT booking (should include ptBookingId)
        long trainerClass2 = insertClass(trainer, roomId, baseTime.plusHours(3), baseTime.plusHours(4), "FULL");
        long bookedOverlapSlot = insertSlot(trainer, baseTime.plusHours(3), baseTime.plusHours(4), "BOOKED");
        long bookedOverlapPt = insertPtBooking(otherMember, trainer, bookedOverlapSlot, otherMemberPackageId, "CONFIRMED");

        // C. MEMBER_OVERLAP: ClassBooking vs PTBooking
        long memberClassA = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(6), baseTime.plusHours(7), "SCHEDULED");
        insertClassBooking(member, memberPackageId, memberClassA, "CONFIRMED");
        long memberPtSlotA = insertSlot(trainer, baseTime.plusHours(6).plusMinutes(15), baseTime.plusHours(7).plusMinutes(15), "BOOKED");
        long memberPtA = insertPtBooking(member, trainer, memberPtSlotA, memberPackageId, "PENDING");

        // D. MEMBER_OVERLAP: ClassBooking vs ClassBooking
        long memberClassB1 = insertClass(trainer, roomId, baseTime.plusHours(9), baseTime.plusHours(10), "SCHEDULED");
        long memberClassB2 = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(9).plusMinutes(30), baseTime.plusHours(10).plusMinutes(30), "SCHEDULED");
        insertClassBooking(member, memberPackageId, memberClassB1, "CONFIRMED");
        insertClassBooking(member, memberPackageId, memberClassB2, "CONFIRMED");

        // E. MEMBER_OVERLAP: PTBooking vs PTBooking
        long memberPtSlotC1 = insertSlot(trainer, baseTime.plusHours(12), baseTime.plusHours(13), "BOOKED");
        long memberPtSlotC2 = insertSlot(otherTrainer, baseTime.plusHours(12).plusMinutes(20), baseTime.plusHours(13).plusMinutes(20), "BOOKED");
        long memberPtC1 = insertPtBooking(member, trainer, memberPtSlotC1, memberPackageId, "CONFIRMED");
        long memberPtC2 = insertPtBooking(member, otherTrainer, memberPtSlotC2, memberPackageId, "PENDING");

        // Non-conflicts that must be ignored: CANCELLED booking
        long cancelledClass = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(15), baseTime.plusHours(16), "CANCELLED");
        insertClassBooking(member, memberPackageId, cancelledClass, "CONFIRMED");
        long nonConflictSlot = insertSlot(trainer, baseTime.plusHours(15), baseTime.plusHours(16), "BOOKED");
        insertPtBooking(member, trainer, nonConflictSlot, memberPackageId, "REJECTED");

        send(get("/admin/classes/conflicts"), admin, null)
                .andExpect(status().isOk())
                // A: TRAINER_PT_OVERLAP (AVAILABLE slot)
                .andExpect(jsonPath("$.conflicts[?(@.type == 'TRAINER_PT_OVERLAP' && @.firstClassId == " + trainerClass1 + " && @.trainerTimeSlotId == " + availOverlapSlot + ")]", hasSize(1)))
                .andExpect(jsonPath("$.conflicts[?(@.type == 'TRAINER_PT_OVERLAP' && @.firstClassId == " + trainerClass1 + " && @.trainerTimeSlotId == " + availOverlapSlot + ")].trainerId", hasItem((int) trainer.id())))
                .andExpect(jsonPath("$.conflicts[?(@.type == 'TRAINER_PT_OVERLAP' && @.firstClassId == " + trainerClass1 + " && @.trainerTimeSlotId == " + availOverlapSlot + ")].ptBookingId").isEmpty())
                // B: TRAINER_PT_OVERLAP (BOOKED slot with ptBookingId)
                .andExpect(jsonPath("$.conflicts[?(@.type == 'TRAINER_PT_OVERLAP' && @.firstClassId == " + trainerClass2 + " && @.trainerTimeSlotId == " + bookedOverlapSlot + ")].ptBookingId", hasItem((int) bookedOverlapPt)))
                // C: MEMBER_OVERLAP (ClassBooking vs PTBooking)
                .andExpect(jsonPath("$.conflicts[?(@.type == 'MEMBER_OVERLAP' && @.memberId == " + member.id() + " && @.firstClassId == " + memberClassA + " && @.ptBookingId == " + memberPtA + ")].trainerTimeSlotId", hasItem((int) memberPtSlotA)))
                // D: MEMBER_OVERLAP (ClassBooking vs ClassBooking)
                .andExpect(jsonPath("$.conflicts[?(@.type == 'MEMBER_OVERLAP' && @.memberId == " + member.id() + " && @.firstClassId == " + memberClassB1 + " && @.secondClassId == " + memberClassB2 + ")]", hasSize(1)))
                // E: MEMBER_OVERLAP (PTBooking vs PTBooking)
                .andExpect(jsonPath("$.conflicts[?(@.type == 'MEMBER_OVERLAP' && @.memberId == " + member.id() + " && @.ptBookingId == " + memberPtC1 + " && @.secondPtBookingId == " + memberPtC2 + ")]", hasSize(1)))
                // Ignored: cancelled class / rejected PT
                .andExpect(jsonPath("$.conflicts[?(@.firstClassId == " + cancelledClass + ")]").isEmpty());
    }

    @Test
    void completedGymClassDoesNotBlockNewClassUpdateRestoreTrainerSlotOrPtBooking() throws Exception {
        insertClass(trainer, roomId, baseTime, baseTime.plusHours(1), "COMPLETED");
        insertClass(trainer, otherRoomId, baseTime.plusHours(2), baseTime.plusHours(3), "COMPLETED");
        insertClass(trainer, roomId, baseTime.plusHours(4), baseTime.plusHours(5), "COMPLETED");

        // Creating a new class on the same trainer/room/window as a COMPLETED class is allowed
        send(post("/admin/classes"), admin, createClassJson(trainer.id(), roomId, baseTime, baseTime.plusHours(1)))
                .andExpect(status().isCreated());

        // Creating a trainer time slot overlapping a COMPLETED class is allowed, and booking PT on it is allowed
        send(post("/trainers/time-slots"), trainer, slotJson(baseTime.plusHours(2), baseTime.plusHours(3)))
                .andExpect(status().isCreated());
        long slotOverCompletedClass = jdbc.queryForObject(
                "SELECT id FROM trainer_time_slots WHERE trainer_id = ? AND start_time = ?",
                Long.class, trainer.id(), baseTime.plusHours(2));
        send(post("/pt-bookings"), member, ptBookingJson(slotOverCompletedClass, memberPackageId))
                .andExpect(status().isCreated());

        // Moving an existing class onto a COMPLETED class window is allowed
        long movableClass = insertClass(trainer, roomId, baseTime.plusHours(6), baseTime.plusHours(7), "SCHEDULED");
        send(patch("/admin/classes/{id}", movableClass), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(4)), ISO.format(baseTime.plusHours(5))))
                .andExpect(status().isOk());

        // Restoring a CANCELLED class onto a COMPLETED class window is allowed
        insertClass(otherTrainer, otherRoomId, baseTime.plusHours(8), baseTime.plusHours(9), "COMPLETED");
        long cancelledClass = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(8), baseTime.plusHours(9), "CANCELLED");
        send(patch("/admin/classes/{id}/restore", cancelledClass), admin, null)
                .andExpect(status().isOk());
    }

    @Test
    void completedBookingDuringOngoingSessionBlocksMemberDoubleBooking() throws Exception {
        // Member checked in early to an ongoing 2-hour class (status COMPLETED, class still SCHEDULED)
        long ongoingClass = insertClass(trainer, roomId, baseTime, baseTime.plusHours(2), "SCHEDULED");
        insertClassBooking(member, memberPackageId, ongoingClass, "COMPLETED");

        // Member checked in early to an ongoing 2-hour PT session (status COMPLETED)
        long ongoingPtSlot = insertSlot(trainer, baseTime.plusHours(4), baseTime.plusHours(6), "BOOKED");
        insertPtBooking(member, trainer, ongoingPtSlot, memberPackageId, "COMPLETED");

        // Overlapping class booking against COMPLETED class booking -> rejected
        long overlapClass1 = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(1), baseTime.plusHours(2), "SCHEDULED");
        send(post("/class-bookings"), member, "{\"gymClassId\":%d,\"memberPackageId\":%d}".formatted(overlapClass1, memberPackageId))
                .andExpect(status().isBadRequest());

        // Overlapping PT booking against COMPLETED class booking -> rejected
        long overlapPtSlot1 = insertSlot(otherTrainer, baseTime.plusHours(1), baseTime.plusHours(2), "AVAILABLE");
        send(post("/pt-bookings"), member, ptBookingJson(overlapPtSlot1, memberPackageId))
                .andExpect(status().isBadRequest());

        // Overlapping class booking against COMPLETED PT booking -> rejected
        long overlapClass2 = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(5), baseTime.plusHours(6), "SCHEDULED");
        send(post("/class-bookings"), member, "{\"gymClassId\":%d,\"memberPackageId\":%d}".formatted(overlapClass2, memberPackageId))
                .andExpect(status().isBadRequest());

        // Overlapping PT booking against COMPLETED PT booking -> rejected
        long overlapPtSlot2 = insertSlot(otherTrainer, baseTime.plusHours(5), baseTime.plusHours(6), "AVAILABLE");
        send(post("/pt-bookings"), member, ptBookingJson(overlapPtSlot2, memberPackageId))
                .andExpect(status().isBadRequest());

        // Moving another class with member enrolled onto COMPLETED class or PT window -> rejected
        long movableClass = insertClass(otherTrainer, otherRoomId, baseTime.plusHours(8), baseTime.plusHours(9), "SCHEDULED");
        insertClassBooking(member, memberPackageId, movableClass, "CONFIRMED");
        send(patch("/admin/classes/{id}", movableClass), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(1)), ISO.format(baseTime.plusHours(2))))
                .andExpect(status().isBadRequest());
        send(patch("/admin/classes/{id}", movableClass), admin, """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(baseTime.plusHours(5)), ISO.format(baseTime.plusHours(6))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminConflictsApiAvoidsNPlusOneQueriesAcrossAllFiveConflictTypes() throws Exception {
        // Seed multiple pairs of every conflict type so N+1 would explode statement count
        for (int i = 0; i < 3; i++) {
            LocalDateTime t = baseTime.plusDays(i + 1);
            long c1 = insertClass(trainer, roomId, t, t.plusHours(1), "SCHEDULED");
            long c2 = insertClass(trainer, roomId, t.plusMinutes(15), t.plusMinutes(75), "SCHEDULED");
            long ptSlot = insertSlot(trainer, t.plusMinutes(20), t.plusMinutes(80), "BOOKED");
            insertPtBooking(member, trainer, ptSlot, memberPackageId, "CONFIRMED");
            insertClassBooking(member, memberPackageId, c1, "CONFIRMED");
            insertClassBooking(member, memberPackageId, c2, "CONFIRMED");
            long ptSlot2 = insertSlot(otherTrainer, t.plusMinutes(25), t.plusMinutes(85), "BOOKED");
            insertPtBooking(member, otherTrainer, ptSlot2, memberPackageId, "PENDING");
        }

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean previouslyEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        stats.clear();
        try {
            send(get("/admin/classes/conflicts"), admin, null)
                    .andExpect(status().isOk());
            long statementCount = stats.getPrepareStatementCount();
            // 1 auth/user query (if any) + 5 conflict queries + 1 batch PT lookup <= 8 statements total (no N+1)
            assertThat(statementCount).isLessThanOrEqualTo(8L);
        } finally {
            stats.setStatisticsEnabled(previouslyEnabled);
        }
    }

    // =========================================================
    // HELPERS
    // =========================================================

    private String createClassJson(long trainerId, long targetRoomId, LocalDateTime start, LocalDateTime end) {
        return """
                {
                  "title": "%s",
                  "classTypeId": %d,
                  "trainerId": %d,
                  "roomId": %d,
                  "maxCapacity": 10,
                  "startTime": "%s",
                  "endTime": "%s"
                }
                """.formatted(fixture, classTypeId, trainerId, targetRoomId, ISO.format(start), ISO.format(end));
    }

    private String slotJson(LocalDateTime start, LocalDateTime end) {
        return """
                {"startTime":"%s","endTime":"%s"}
                """.formatted(ISO.format(start), ISO.format(end));
    }

    private String ptBookingJson(long slotId, long pkgId) {
        return """
                {"trainerTimeSlotId":%d,"memberPackageId":%d,"sessionNote":"Conflict QA"}
                """.formatted(slotId, pkgId);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Actor actor, String body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request.with(user(actor.email()).roles(actor.role())));
    }

    private Actor actor(String name, String role) {
        String email = fixture + "-" + name + "@example.test";
        long id = insert("""
                INSERT INTO users(email, password, full_name, role, status, created_at, updated_at)
                VALUES (?, 'unused-test-password', ?, ?, 'ACTIVE', now(), now()) RETURNING id
                """, email, name, role);
        return new Actor(id, email, role);
    }

    private long enrollment(Actor actor, long planId) {
        return insert("""
                INSERT INTO member_packages(start_date, end_date, sessions_remaining, status, member_id, package_id)
                VALUES (current_date, current_date + 30, 10, 'ACTIVE', ?, ?) RETURNING id
                """, actor.id(), planId);
    }

    private long insertClass(Actor classTrainer, long targetRoomId, LocalDateTime start, LocalDateTime end, String status) {
        return insert("""
                INSERT INTO gym_classes(title, max_capacity, current_count, start_time, end_time,
                    status, class_type_id, trainer_id, room_id, created_by)
                VALUES (?, 10, 0, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, fixture, start, end, status, classTypeId, classTrainer.id(), targetRoomId, admin.id());
    }

    private long insertSlot(Actor slotTrainer, LocalDateTime start, LocalDateTime end, String status) {
        return insert("""
                INSERT INTO trainer_time_slots(start_time, end_time, status, trainer_id)
                VALUES (?, ?, ?, ?) RETURNING id
                """, start, end, status, slotTrainer.id());
    }

    private long insertClassBooking(Actor targetMember, long pkgId, long gymClassId, String status) {
        if ("CONFIRMED".equals(status)) {
            jdbc.update("UPDATE gym_classes SET current_count = current_count + 1 WHERE id = ?", gymClassId);
        }
        return insert("""
                INSERT INTO class_bookings(booked_at, attendance_status, status, member_id, member_package_id, gym_class_id)
                VALUES (now(), 'NOT_MARKED', ?, ?, ?, ?) RETURNING id
                """, status, targetMember.id(), pkgId, gymClassId);
    }

    private long insertPtBooking(Actor targetMember, Actor targetTrainer, long slotId, long pkgId, String status) {
        return insert("""
                INSERT INTO pt_bookings(session_note, status, attendance_status, booked_at, member_id, trainer_id,
                    trainer_time_slot_id, member_package_id)
                VALUES ('QA training', ?, 'NOT_MARKED', now(), ?, ?, ?, ?) RETURNING id
                """, status, targetMember.id(), targetTrainer.id(), slotId, pkgId);
    }

    private long insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private record Actor(long id, String email, String role) {}
}
