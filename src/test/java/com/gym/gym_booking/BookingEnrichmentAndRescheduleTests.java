package com.gym.gym_booking;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(BookingEnrichmentAndRescheduleTests.FixedClockConfiguration.class)
class BookingEnrichmentAndRescheduleTests {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2024-03-09T17:00:00Z"), ZoneId.of("America/New_York"));
    // 2024-03-09 12:00 EST -> +24 real hours across spring-forward DST = 2024-03-10 13:00 EDT
    private static final LocalDateTime RESCHEDULE_CUTOFF = LocalDateTime.parse("2024-03-10T13:00:00");
    private static final LocalDateTime CLOCK_NOW = LocalDateTime.ofInstant(FIXED_CLOCK.instant(), FIXED_CLOCK.getZone());
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfiguration {
        @Bean
        @Primary
        Clock fixedClock() {
            return FIXED_CLOCK;
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private final String fixture = "wave23-qa-" + UUID.randomUUID();
    private Actor admin;
    private Actor trainer;
    private Actor otherTrainer;
    private Actor member;
    private Actor otherMember;
    private long classTypeId;
    private long roomId;
    private long memberPackageId;
    private long otherMemberPackageId;

    @BeforeEach
    void setUp() {
        admin = actor("admin", "Admin User", "ADMIN");
        trainer = actor("trainer", "Coach Alpha", "TRAINER");
        otherTrainer = actor("other-trainer", "Coach Beta", "TRAINER");
        member = actor("member", "Member One", "MEMBER");
        otherMember = actor("other-member", "Member Two", "MEMBER");

        classTypeId = insert("INSERT INTO class_types(name, is_active) VALUES (?, true) RETURNING id", fixture + "-Yoga");
        roomId = insert("INSERT INTO rooms(name, capacity, status) VALUES (?, 20, 'ACTIVE') RETURNING id", fixture + "-StudioA");

        long planId = insert("""
                INSERT INTO packages(name, price, duration_days, session_count, is_active)
                VALUES (?, 100, 30, 10, true) RETURNING id
                """, fixture);
        memberPackageId = enrollment(member, planId, 5);
        otherMemberPackageId = enrollment(otherMember, planId, 5);
    }

    // =========================================================
    // PART B: ENRICHED ClassBookingResponseDTO + NO N+1
    // =========================================================

    @Test
    void classBookingEndpointsReturnEnrichedFieldsWithoutNPlusOne() throws Exception {
        LocalDateTime start1 = CLOCK_NOW.plusDays(3).withNano(0);
        LocalDateTime start2 = CLOCK_NOW.plusDays(4).withNano(0);
        LocalDateTime start3 = CLOCK_NOW.plusDays(5).withNano(0);

        long class1 = insertClass("Morning Flow", trainer, roomId, start1, start1.plusHours(1), "SCHEDULED");
        long class2 = insertClass("Evening Core", otherTrainer, roomId, start2, start2.plusHours(1), "SCHEDULED");
        long class3 = insertClass("Power Stretch", trainer, roomId, start3, start3.plusHours(1), "SCHEDULED");

        long booking1 = insertClassBooking(member, memberPackageId, class1, "CONFIRMED");
        insertClassBooking(member, memberPackageId, class2, "CONFIRMED");
        insertClassBooking(member, memberPackageId, class3, "CONFIRMED");

        entityManager.flush();
        entityManager.clear();

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean prev = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        stats.clear();
        try {
            // GET /class-bookings/me (list)
            send(get("/class-bookings/me").param("size", "10"), member, null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(3)))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].memberId").value(org.hamcrest.Matchers.hasItem((int) member.id())))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].memberName").value(org.hamcrest.Matchers.hasItem("Member One")))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].gymClassId").value(org.hamcrest.Matchers.hasItem((int) class1)))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].gymClassTitle").value(org.hamcrest.Matchers.hasItem("Morning Flow")))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].classTypeName").value(org.hamcrest.Matchers.hasItem(fixture + "-Yoga")))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].trainerId").value(org.hamcrest.Matchers.hasItem((int) trainer.id())))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].trainerName").value(org.hamcrest.Matchers.hasItem("Coach Alpha")))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].roomId").value(org.hamcrest.Matchers.hasItem((int) roomId)))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].roomName").value(org.hamcrest.Matchers.hasItem(fixture + "-StudioA")))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].startTime").value(org.hamcrest.Matchers.hasItem(ISO.format(start1))))
                    .andExpect(jsonPath("$.content[?(@.id == " + booking1 + ")].endTime").value(org.hamcrest.Matchers.hasItem(ISO.format(start1.plusHours(1)))));

            // Bounded SQL: user lookup + entity-graph page query (+ optional count) <= 4 statements (without @EntityGraph, 3 bookings trigger 10+ queries)
            assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(4L);
        } finally {
            stats.setStatisticsEnabled(prev);
        }

        // GET /class-bookings/me/{id}
        send(get("/class-bookings/me/{id}", booking1), member, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberName").value("Member One"))
                .andExpect(jsonPath("$.gymClassTitle").value("Morning Flow"))
                .andExpect(jsonPath("$.classTypeName").value(fixture + "-Yoga"))
                .andExpect(jsonPath("$.trainerId").value(trainer.id()))
                .andExpect(jsonPath("$.trainerName").value("Coach Alpha"))
                .andExpect(jsonPath("$.roomId").value(roomId))
                .andExpect(jsonPath("$.roomName").value(fixture + "-StudioA"))
                .andExpect(jsonPath("$.startTime").value(ISO.format(start1)))
                .andExpect(jsonPath("$.endTime").value(ISO.format(start1.plusHours(1))));

        // GET /class-bookings/classes/{gymClassId} (trainer)
        send(get("/class-bookings/classes/{gymClassId}", class1), trainer, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].memberName").value("Member One"))
                .andExpect(jsonPath("$.content[0].gymClassTitle").value("Morning Flow"))
                .andExpect(jsonPath("$.content[0].roomName").value(fixture + "-StudioA"));

        // GET /class-bookings/{id} (admin)
        send(get("/class-bookings/{id}", booking1), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberName").value("Member One"))
                .andExpect(jsonPath("$.trainerName").value("Coach Alpha"));
    }

    // =========================================================
    // PART C: PATCH /pt-bookings/{id}/reschedule
    // =========================================================

    @Test
    void memberCanRescheduleConfirmedPtBookingAtExactly24HoursAndSlotsSwapWithoutChargingPackage() throws Exception {
        long oldSlot = insertSlot(trainer, RESCHEDULE_CUTOFF, RESCHEDULE_CUTOFF.plusHours(1), "BOOKED");
        LocalDateTime newStart = RESCHEDULE_CUTOFF.plusDays(2);
        long newSlot = insertSlot(trainer, newStart, newStart.plusHours(1), "AVAILABLE");
        long booking = insertPtBooking(member, trainer, oldSlot, memberPackageId, "CONFIRMED");

        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(newSlot))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(booking))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.trainerTimeSlotId").value(newSlot))
                .andExpect(jsonPath("$.timeSlotId").value(newSlot))
                .andExpect(jsonPath("$.startTime").value(ISO.format(newStart)))
                .andExpect(jsonPath("$.endTime").value(ISO.format(newStart.plusHours(1))))
                .andExpect(jsonPath("$.message").value("PT booking rescheduled successfully"));

        entityManager.flush();
        entityManager.clear();

        assertThat(slotStatus(oldSlot)).isEqualTo("AVAILABLE");
        assertThat(slotStatus(newSlot)).isEqualTo("BOOKED");
        assertThat(bookingSlotId(booking)).isEqualTo(newSlot);
        assertThat(remaining(memberPackageId)).isEqualTo(5);
    }

    @Test
    void memberCanReschedulePendingPtBookingPreservingPendingStatusAndSupportingJsonAliases() throws Exception {
        long oldSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.plusHours(5), RESCHEDULE_CUTOFF.plusHours(6), "BOOKED");
        long newSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.plusDays(3), RESCHEDULE_CUTOFF.plusDays(3).plusHours(1), "AVAILABLE");
        long booking = insertPtBooking(member, trainer, oldSlot, memberPackageId, "PENDING");

        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTrainerTimeSlotId\":%d}".formatted(newSlot))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.trainerTimeSlotId").value(newSlot))
                .andExpect(jsonPath("$.timeSlotId").value(newSlot))
                .andExpect(jsonPath("$.message").value("PT booking rescheduled successfully"));

        entityManager.flush();
        entityManager.clear();

        assertThat(slotStatus(oldSlot)).isEqualTo("AVAILABLE");
        assertThat(slotStatus(newSlot)).isEqualTo("BOOKED");
        assertThat(remaining(memberPackageId)).isEqualTo(5);
    }

    @Test
    void memberCannotRescheduleInside24HoursOrAfterStartReturnsDeadlineExceeded() throws Exception {
        long insideCutoffSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.minusSeconds(1), RESCHEDULE_CUTOFF.plusHours(1), "BOOKED");
        long targetSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.plusDays(2), RESCHEDULE_CUTOFF.plusDays(2).plusHours(1), "AVAILABLE");
        long insideBooking = insertPtBooking(member, trainer, insideCutoffSlot, memberPackageId, "CONFIRMED");

        send(patch("/pt-bookings/{id}/reschedule", insideBooking), member, "{\"newTimeSlotId\":%d}".formatted(targetSlot))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEADLINE_EXCEEDED"))
                .andExpect(jsonPath("$.message").value("Cannot reschedule booking less than 24 hours before start time"));

        assertThat(slotStatus(insideCutoffSlot)).isEqualTo("BOOKED");
        assertThat(slotStatus(targetSlot)).isEqualTo("AVAILABLE");

        long startedSlot = insertSlot(trainer, CLOCK_NOW.minusMinutes(15), CLOCK_NOW.plusMinutes(45), "BOOKED");
        long startedBooking = insertPtBooking(member, trainer, startedSlot, memberPackageId, "CONFIRMED");

        send(patch("/pt-bookings/{id}/reschedule", startedBooking), member, "{\"newTimeSlotId\":%d}".formatted(targetSlot))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEADLINE_EXCEEDED"));
    }

    @Test
    void rescheduleRejectsOwnershipRoleSameSlotWrongTrainerUnavailablePastIneligibleStatusAndConflicts() throws Exception {
        long oldSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.plusDays(1), RESCHEDULE_CUTOFF.plusDays(1).plusHours(1), "BOOKED");
        long validNewSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.plusDays(2), RESCHEDULE_CUTOFF.plusDays(2).plusHours(1), "AVAILABLE");
        long booking = insertPtBooking(member, trainer, oldSlot, memberPackageId, "CONFIRMED");

        // Missing body field -> 400 validation
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{}")
                .andExpect(status().isBadRequest());

        // Non-MEMBER -> 403
        send(patch("/pt-bookings/{id}/reschedule", booking), trainer, "{\"newTimeSlotId\":%d}".formatted(validNewSlot))
                .andExpect(status().isForbidden());

        // Different member (not owner) even when passing same slot -> 400 ownership error (no IDOR same-slot oracle)
        send(patch("/pt-bookings/{id}/reschedule", booking), otherMember, "{\"newTimeSlotId\":%d}".formatted(oldSlot))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("You cannot reschedule this booking"));

        // Different member (not owner) with valid slot -> 400
        send(patch("/pt-bookings/{id}/reschedule", booking), otherMember, "{\"newTimeSlotId\":%d}".formatted(validNewSlot))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("You cannot reschedule this booking"));

        // Same slot -> 400
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(oldSlot))
                .andExpect(status().isBadRequest());

        // Different trainer -> 400
        long otherTrainerSlot = insertSlot(otherTrainer, RESCHEDULE_CUTOFF.plusDays(3), RESCHEDULE_CUTOFF.plusDays(3).plusHours(1), "AVAILABLE");
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(otherTrainerSlot))
                .andExpect(status().isBadRequest());

        // BOOKED or INACTIVE target slot -> 400
        long bookedSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.plusDays(4), RESCHEDULE_CUTOFF.plusDays(4).plusHours(1), "BOOKED");
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(bookedSlot))
                .andExpect(status().isBadRequest());

        long inactiveSlot = insertSlot(trainer, RESCHEDULE_CUTOFF.plusDays(5), RESCHEDULE_CUTOFF.plusDays(5).plusHours(1), "INACTIVE");
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(inactiveSlot))
                .andExpect(status().isBadRequest());

        // Past target slot -> 400
        long pastSlot = insertSlot(trainer, CLOCK_NOW.minusHours(2), CLOCK_NOW.minusHours(1), "AVAILABLE");
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(pastSlot))
                .andExpect(status().isBadRequest());

        // Ineligible statuses (CANCELLED, REJECTED, COMPLETED, NO_SHOW) -> 400
        for (String ineligibleStatus : new String[]{"CANCELLED", "REJECTED", "COMPLETED", "NO_SHOW"}) {
            long s = insertSlot(trainer, RESCHEDULE_CUTOFF.plusDays(6), RESCHEDULE_CUTOFF.plusDays(6).plusHours(1), "AVAILABLE");
            long b = insertPtBooking(member, trainer, s, memberPackageId, ineligibleStatus);
            send(patch("/pt-bookings/{id}/reschedule", b), member, "{\"newTimeSlotId\":%d}".formatted(validNewSlot))
                    .andExpect(status().isBadRequest());
        }

        // Member has overlapping CONFIRMED class booking at target slot -> 400
        LocalDateTime conflictClassTime = RESCHEDULE_CUTOFF.plusDays(7);
        long slotDuringMemberClass = insertSlot(trainer, conflictClassTime, conflictClassTime.plusHours(1), "AVAILABLE");
        long memberClass = insertClass("Overlap Class", otherTrainer, roomId, conflictClassTime, conflictClassTime.plusHours(1), "SCHEDULED");
        insertClassBooking(member, memberPackageId, memberClass, "CONFIRMED");
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(slotDuringMemberClass))
                .andExpect(status().isBadRequest());

        // Member has overlapping active PT booking at target slot -> 400
        LocalDateTime conflictPtTime = RESCHEDULE_CUTOFF.plusDays(8);
        long slotDuringMemberPt = insertSlot(trainer, conflictPtTime, conflictPtTime.plusHours(1), "AVAILABLE");
        long otherPtSlot = insertSlot(otherTrainer, conflictPtTime.plusMinutes(30), conflictPtTime.plusMinutes(90), "BOOKED");
        insertPtBooking(member, otherTrainer, otherPtSlot, memberPackageId, "PENDING");
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(slotDuringMemberPt))
                .andExpect(status().isBadRequest());

        // Trainer has overlapping active GymClass at target slot -> 400
        LocalDateTime trainerClassTime = RESCHEDULE_CUTOFF.plusDays(9);
        long slotDuringTrainerClass = insertSlot(trainer, trainerClassTime, trainerClassTime.plusHours(1), "AVAILABLE");
        insertClass("Trainer Busy Class", trainer, roomId, trainerClassTime, trainerClassTime.plusHours(1), "SCHEDULED");
        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(slotDuringTrainerClass))
                .andExpect(status().isBadRequest());
    }

    @Test
    void memberCanRescheduleToSlotOverlappingOriginalSlotWithoutSelfConflict() throws Exception {
        LocalDateTime oldStart = RESCHEDULE_CUTOFF.plusDays(1);
        long oldSlot = insertSlot(trainer, oldStart, oldStart.plusHours(1), "BOOKED");
        long overlappingNewSlot = insertSlot(trainer, oldStart.plusMinutes(30), oldStart.plusMinutes(90), "AVAILABLE");
        long booking = insertPtBooking(member, trainer, oldSlot, memberPackageId, "CONFIRMED");

        send(patch("/pt-bookings/{id}/reschedule", booking), member, "{\"newTimeSlotId\":%d}".formatted(overlappingNewSlot))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.trainerTimeSlotId").value(overlappingNewSlot))
                .andExpect(jsonPath("$.timeSlotId").value(overlappingNewSlot))
                .andExpect(jsonPath("$.message").value("PT booking rescheduled successfully"));

        entityManager.flush();
        entityManager.clear();

        assertThat(slotStatus(oldSlot)).isEqualTo("AVAILABLE");
        assertThat(slotStatus(overlappingNewSlot)).isEqualTo("BOOKED");
        assertThat(bookingSlotId(booking)).isEqualTo(overlappingNewSlot);
    }

    // =========================================================
    // HELPERS
    // =========================================================

    private ResultActions send(MockHttpServletRequestBuilder request, Actor actor, String body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request.with(user(actor.email()).roles(actor.role())));
    }

    private Actor actor(String slug, String fullName, String role) {
        String email = fixture + "-" + slug + "@example.test";
        long id = insert("""
                INSERT INTO users(email, password, full_name, role, status, created_at, updated_at)
                VALUES (?, 'unused-test-password', ?, ?, 'ACTIVE', now(), now()) RETURNING id
                """, email, fullName, role);
        return new Actor(id, email, role);
    }

    private long enrollment(Actor actor, long planId, int sessions) {
        return insert("""
                INSERT INTO member_packages(start_date, end_date, sessions_remaining, status, member_id, package_id)
                VALUES (current_date - 1, current_date + 30, ?, 'ACTIVE', ?, ?) RETURNING id
                """, sessions, actor.id(), planId);
    }

    private long insertClass(String title, Actor classTrainer, long targetRoomId, LocalDateTime start, LocalDateTime end, String status) {
        return insert("""
                INSERT INTO gym_classes(title, max_capacity, current_count, start_time, end_time,
                    status, class_type_id, trainer_id, room_id, created_by)
                VALUES (?, 10, 0, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, title, start, end, status, classTypeId, classTrainer.id(), targetRoomId, admin.id());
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

    private String slotStatus(long slotId) {
        return jdbc.queryForObject("SELECT status FROM trainer_time_slots WHERE id = ?", String.class, slotId);
    }

    private long bookingSlotId(long bookingId) {
        return jdbc.queryForObject("SELECT trainer_time_slot_id FROM pt_bookings WHERE id = ?", Long.class, bookingId);
    }

    private int remaining(long pkgId) {
        return jdbc.queryForObject("SELECT sessions_remaining FROM member_packages WHERE id = ?", Integer.class, pkgId);
    }

    private long insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private record Actor(long id, String email, String role) {}
}
