package com.gym.gym_booking;

import jakarta.persistence.EntityManager;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(TrainingWorkflowTests.FixedClockConfiguration.class)
class TrainingWorkflowTests {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2024-03-09T17:00:00Z"), ZoneId.of("America/New_York"));
    // The spring-forward transition makes this local time 25 wall-clock hours after the fixed clock.
    private static final LocalDateTime CANCELLATION_CUTOFF = LocalDateTime.parse("2024-03-10T13:00:00");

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

    private final String fixture = "training-qa-" + UUID.randomUUID();
    private Actor admin;
    private Actor trainer;
    private Actor otherTrainer;
    private Actor member;
    private Actor otherMember;
    private long enrollment;
    private long otherEnrollment;
    private long classId;

    @BeforeEach
    void createFixtures() {
        admin = actor("admin", "ADMIN");
        trainer = actor("trainer", "TRAINER");
        otherTrainer = actor("other-trainer", "TRAINER");
        member = actor("member", "MEMBER");
        otherMember = actor("other-member", "MEMBER");
        long plan = insert("""
                INSERT INTO packages(name, price, duration_days, session_count, is_active)
                VALUES (?, 100, 30, 5, true) RETURNING id
                """, fixture);
        enrollment = enrollment(member, plan);
        otherEnrollment = enrollment(otherMember, plan);
        long type = insert("INSERT INTO class_types(name, is_active) VALUES (?, true) RETURNING id", fixture);
        long room = insert("INSERT INTO rooms(name, capacity, status) VALUES (?, 20, 'ACTIVE') RETURNING id", fixture);
        classId = insert("""
                INSERT INTO gym_classes(title, max_capacity, current_count, start_time, end_time,
                    status, class_type_id, trainer_id, room_id, created_by)
                VALUES (?, 5, 0, localtimestamp + interval '3 days', localtimestamp + interval '3 days 1 hour',
                    'SCHEDULED', ?, ?, ?, ?) RETURNING id
                """, fixture, type, trainer.id(), room, admin.id());
    }

    @Test
    void cancellingAClassRefundsOutstandingBookingsExactlyOnceAndRestoringDoesNotRebook() throws Exception {
        long booking = classBooking(member, enrollment, "CONFIRMED");
        long completed = classBooking(otherMember, otherEnrollment, "COMPLETED");

        send(patch("/admin/classes/{id}/cancel", classId), admin, "{\"reason\":\"Trainer unavailable\"}")
                .andExpect(status().isOk());
        send(patch("/admin/classes/{id}/cancel", classId), admin, null).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT status FROM class_bookings WHERE id = ?", String.class, booking))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT cancellation_reason FROM class_bookings WHERE id = ?", String.class, booking))
                .isEqualTo("Trainer unavailable");
        assertThat(jdbc.queryForObject("SELECT status FROM class_bookings WHERE id = ?", String.class, completed))
                .isEqualTo("COMPLETED");
        assertThat(remaining(enrollment)).isEqualTo(5);
        assertThat(remaining(otherEnrollment)).isEqualTo(4);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'BOOKING_CANCELLED'
                """, Integer.class, member.id())).isEqualTo(1);

        send(patch("/admin/classes/{id}/restore", classId), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.currentCount").value(1));
        assertThat(jdbc.queryForObject("SELECT status FROM class_bookings WHERE id = ?", String.class, booking))
                .isEqualTo("CANCELLED");
    }

    @Test
    void restoringLegacyCancelledClassDoesNotReinstateUnrefundedBookings() throws Exception {
        long booking = classBooking(member, enrollment, "CONFIRMED");
        jdbc.update("UPDATE gym_classes SET status = 'CANCELLED' WHERE id = ?", classId);

        send(patch("/admin/classes/{id}/restore", classId), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.currentCount").value(0));

        assertThat(jdbc.queryForObject("SELECT status FROM class_bookings WHERE id = ?", String.class, booking))
                .isEqualTo("CANCELLED");
        assertThat(remaining(enrollment)).isEqualTo(5);
    }

    @Test
    void cancellationAcceptsJsonReasonAndKeepsQueryCompatibility() throws Exception {
        long first = classBooking(member, enrollment, "CONFIRMED");
        long second = classBooking(otherMember, otherEnrollment, "CONFIRMED");

        send(patch("/class-bookings/{id}/cancel", first).param("reason", "Legacy reason"),
                member, "{\"cancelReason\":\"Reason from browser\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancellationReason").value("Reason from browser"));
        send(patch("/class-bookings/{id}/cancel", second).param("reason", "Legacy reason"), otherMember, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancellationReason").value("Legacy reason"));
    }

    @Test
    void memberCanCancelClassAtExactlyTwentyFourHours() throws Exception {
        long booking = classBooking(member, enrollment, "CONFIRMED");
        moveClassTo(CANCELLATION_CUTOFF);

        send(patch("/class-bookings/{id}/cancel", booking), member, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void memberCannotCancelClassInsideTwentyFourHours() throws Exception {
        long booking = classBooking(member, enrollment, "CONFIRMED");
        moveClassTo(CANCELLATION_CUTOFF.minusSeconds(1));

        send(patch("/class-bookings/{id}/cancel", booking), member, null)
                .andExpect(status().isBadRequest());

        assertThat(remaining(enrollment)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT current_count FROM gym_classes WHERE id = ?", Integer.class, classId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM class_bookings WHERE id = ?", String.class, booking))
                .isEqualTo("CONFIRMED");
    }

    @Test
    void memberCanCancelPtAtExactlyTwentyFourHoursAndReadThePersistedReason() throws Exception {
        long booking = personalBooking(member, enrollment, "CONFIRMED");
        jdbc.update("UPDATE member_packages SET sessions_remaining = 4 WHERE id = ?", enrollment);
        movePtTo(booking, CANCELLATION_CUTOFF);

        send(get("/pt-bookings/me/{id}", booking), member, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancellationReason").doesNotExist());
        send(patch("/pt-bookings/{id}/cancel", booking), member,
                "{\"reason\":\"Legacy reason\",\"cancelReason\":\" Change of plans \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("Change of plans"));

        entityManager.flush();
        entityManager.clear();
        assertThat(remaining(enrollment)).isEqualTo(5);
        assertThat(ptSlotStatus(booking)).isEqualTo("AVAILABLE");
        assertThat(jdbc.queryForObject("SELECT cancellation_reason FROM pt_bookings WHERE id = ?", String.class, booking))
                .isEqualTo("Change of plans");
        send(get("/pt-bookings/me/{id}", booking), member, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancellationReason").value("Change of plans"));
    }

    @Test
    void memberCannotCancelPtInsideTwentyFourHours() throws Exception {
        long booking = personalBooking(member, enrollment, "PENDING");
        jdbc.update("UPDATE member_packages SET sessions_remaining = 4 WHERE id = ?", enrollment);
        movePtTo(booking, CANCELLATION_CUTOFF.minusSeconds(1));

        send(patch("/pt-bookings/{id}/cancel", booking), member, "{\"cancelReason\":\"Change of plans\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DEADLINE_EXCEEDED"));

        assertThat(remaining(enrollment)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT status FROM pt_bookings WHERE id = ?", String.class, booking))
                .isEqualTo("PENDING");
        assertThat(ptSlotStatus(booking)).isEqualTo("BOOKED");
    }

    @Test
    void ptCancellationSupportsLegacyJsonReason() throws Exception {
        long booking = personalBooking(member, enrollment, "PENDING");

        send(patch("/pt-bookings/{id}/cancel", booking), member, "{\"reason\":\"Legacy reason\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancellationReason").value("Legacy reason"));
    }

    @Test
    void trainerNotesPersistAndEditingAndDeletionRespectOwnership() throws Exception {
        classBooking(member, enrollment, "CONFIRMED");

        send(post("/progress-notes"), otherTrainer, noteBody(member, "Outside trainer"))
                .andExpect(status().isForbidden());
        send(post("/progress-notes"), member, noteBody(member, "Member cannot create notes"))
                .andExpect(status().isForbidden());
        send(post("/progress-notes"), trainer, noteBody(member, "Steady improvement"))
                .andExpect(status().isCreated());
        long note = jdbc.queryForObject("SELECT id FROM progress_notes WHERE member_id = ?", Long.class, member.id());
        assertThat(jdbc.queryForObject("SELECT trainer_id FROM progress_notes WHERE id = ?", Long.class, note))
                .isEqualTo(trainer.id());

        send(get("/members/{id}/progress-notes", member.id()), member, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].content").value("Steady improvement"));
        send(get("/members/{id}/progress-notes", member.id()), otherMember, null)
                .andExpect(status().isForbidden());
        send(get("/progress-notes/members"), trainer, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(member.id()));
        send(get("/progress-notes"), trainer, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(note));
        send(patch("/progress-notes/{id}", note), otherTrainer, "{\"content\":\"Wrong owner\"}")
                .andExpect(status().isForbidden());
        send(delete("/progress-notes/{id}", note), otherTrainer, null).andExpect(status().isForbidden());
        send(patch("/progress-notes/{id}", note), trainer, "{\"content\":\"Updated note\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").value("Updated note"));
        send(delete("/progress-notes/{id}", note), admin, null).andExpect(status().isNoContent());
        send(get("/members/{id}/progress-notes", member.id()), member, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void reviewsRequireOneCompletedBookingOwnedByTheMember() throws Exception {
        long confirmed = classBooking(member, enrollment, "CONFIRMED");
        long completed = classBooking(member, enrollment, "COMPLETED");
        long pt = personalBooking(member, enrollment, "CONFIRMED");

        send(post("/reviews"), member, reviewBody("classBookingId", confirmed)).andExpect(status().isBadRequest());
        send(post("/reviews"), member, reviewBody("ptBookingId", pt)).andExpect(status().isBadRequest());
        send(post("/reviews"), otherMember, reviewBody("classBookingId", completed)).andExpect(status().isForbidden());
        send(post("/reviews"), member, """
                {"classBookingId":%d,"ptBookingId":%d,"rating":5,"comment":"Ambiguous"}
                """.formatted(completed, pt)).andExpect(status().isBadRequest());
        send(post("/reviews"), member, "{\"rating\":5,\"comment\":\"Missing booking\"}")
                .andExpect(status().isBadRequest());

        send(post("/reviews"), member, reviewBody("classBookingId", completed)).andExpect(status().isCreated());
        send(post("/reviews"), member, reviewBody("classBookingId", completed)).andExpect(status().isConflict());
        jdbc.update("""
                UPDATE trainer_time_slots SET start_time = localtimestamp - interval '2 hours',
                    end_time = localtimestamp - interval '1 hour'
                WHERE id = (SELECT trainer_time_slot_id FROM pt_bookings WHERE id = ?)
                """, pt);
        entityManager.clear();
        send(patch("/pt-bookings/{id}/attendance", pt), trainer, "{\"attendanceStatus\":\"PRESENT\"}")
                .andExpect(status().isOk());
        send(post("/reviews"), member, reviewBody("ptBookingId", pt)).andExpect(status().isCreated());
        send(post("/reviews"), member, reviewBody("ptBookingId", pt)).andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM reviews WHERE member_id = ?", Integer.class, member.id()))
                .isEqualTo(2);
    }


    @Test
    void progressNotesListUsesConfirmedPtRelationshipsAndOwnerCanDelete() throws Exception {
        personalBooking(member, enrollment, "CONFIRMED");
        personalBooking(otherMember, otherEnrollment, "PENDING");

        send(get("/progress-notes/members"), trainer, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(member.id()))
                .andExpect(jsonPath("$.length()").value(1));
        send(post("/progress-notes"), trainer, noteBody(otherMember, "Still pending"))
                .andExpect(status().isForbidden());
        send(post("/progress-notes"), trainer, noteBody(member, "PT progress"))
                .andExpect(status().isCreated());
        long note = jdbc.queryForObject("SELECT id FROM progress_notes WHERE member_id = ?", Long.class, member.id());
        send(get("/members/{id}/progress-notes", member.id()), trainer, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(note));
        send(delete("/progress-notes/{id}", note), trainer, null).andExpect(status().isNoContent());
        send(get("/members/{id}/progress-notes", member.id()), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void reviewModerationIsAdminOnlyAndHiddenReviewsAreNotPublic() throws Exception {
        long completed = classBooking(member, enrollment, "COMPLETED");
        send(post("/reviews"), member, reviewBody("classBookingId", completed)).andExpect(status().isCreated());
        long review = jdbc.queryForObject("SELECT id FROM reviews WHERE member_id = ?", Long.class, member.id());

        send(patch("/reviews/{id}/hide", review), member, null).andExpect(status().isForbidden());
        send(patch("/reviews/{id}/hide", review), admin, null).andExpect(status().isOk());
        mvc.perform(get("/reviews").param("hidden", "true").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + review + ")]").isEmpty());
        send(get("/reviews").param("hidden", "true"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + review + ")]").isNotEmpty());
    }


    @Test
    void scheduleListsRealOverlapsAndIgnoresAdjacentAndCancelledClasses() throws Exception {
        copySchedule("Overlap", 30, "SCHEDULED");
        copySchedule("Adjacent", 60, "SCHEDULED");
        copySchedule("Cancelled", 20, "CANCELLED");
        send(get("/admin/classes/conflicts"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conflicts[?(@.firstClassId == " + classId + ")].type")
                        .value(org.hamcrest.Matchers.containsInAnyOrder("ROOM_OVERLAP", "TRAINER_OVERLAP")));
    }

    private void copySchedule(String title, int offset, String status) {
        jdbc.update("""
                INSERT INTO gym_classes(title, max_capacity, current_count, start_time, end_time,
                    status, class_type_id, trainer_id, room_id, created_by)
                SELECT ?, max_capacity, 0, start_time + (? * interval '1 minute'), end_time + (? * interval '1 minute'),
                    ?, class_type_id, trainer_id, room_id, created_by
                FROM gym_classes WHERE id = ?
                """, title, offset, offset, status, classId);
    }


    @Test
    void analyticsUsesRecordedCapacityRevenueRatingsAndAttendance() throws Exception {
        long complete = classBooking(member, enrollment, "COMPLETED");
        classBooking(otherMember, otherEnrollment, "CONFIRMED");
        long pt = personalBooking(member, enrollment, "COMPLETED");
        jdbc.update("UPDATE gym_classes SET start_time = '2032-03-01 10:00', end_time = '2032-03-01 11:00' WHERE id = ?", classId);
        jdbc.update("UPDATE pt_bookings SET attendance_status = 'PRESENT' WHERE id = ?", pt);
        jdbc.update("""
                UPDATE trainer_time_slots SET start_time = '2032-03-01 12:00', end_time = '2032-03-01 13:00'
                WHERE id = (SELECT trainer_time_slot_id FROM pt_bookings WHERE id = ?)
                """, pt);
        jdbc.update("""
                INSERT INTO reviews (member_id, class_booking_id, rating, hidden, created_at)
                VALUES (?, ?, 4, false, '2032-03-02 12:00')
                """, member.id(), complete);
        jdbc.update("""
                INSERT INTO reviews (member_id, pt_booking_id, rating, hidden, created_at)
                VALUES (?, ?, 1, true, '2032-03-02 12:00')
                """, member.id(), pt);
        jdbc.update("""
                INSERT INTO transactions (member_id, package_id, amount, status, payment_method, transaction_code, created_at, completed_at)
                SELECT member_id, package_id, 150000, 'SUCCESS', 'MOCK', ?, '2032-02-28 12:00', '2032-03-01 23:00'
                FROM member_packages WHERE id = ?
                """, fixture, enrollment);
        jdbc.update("""
                INSERT INTO transactions (member_id, package_id, amount, status, payment_method, transaction_code, created_at, completed_at)
                SELECT member_id, package_id, 30000, 'FAILED', 'MOCK', ?, '2032-03-01 12:00', '2032-03-01 12:00'
                FROM member_packages WHERE id = ?
                """, fixture + "-failed", enrollment);

        send(get("/admin/analytics/top-performers").param("limit", "1")
                        .param("from", "2032-03-01").param("to", "2032-03-01"), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.topClasses[0].classTitle").value(fixture))
                .andExpect(jsonPath("$.topClasses[0].bookingCount").value(2))
                .andExpect(jsonPath("$.topClasses[0].fillRate").value(40.0))
                .andExpect(jsonPath("$.topTrainers[0].trainerId").value(trainer.id()))
                .andExpect(jsonPath("$.topTrainers[0].avgRating").value(4.0))
                .andExpect(jsonPath("$.topTrainers[0].totalPTSessions").value(1));

        for (String period : java.util.List.of("DAILY", "WEEKLY", "MONTHLY")) {
            send(get("/admin/analytics/trends").param("period", period)
                            .param("from", "2032-03-01").param("to", "2032-03-01"), admin, null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.dataPoints[0].label").value(period.equals("MONTHLY") ? "Mar 2032" : "2032-03-01"))
                    .andExpect(jsonPath("$.dataPoints[0].revenue").value(150000))
                    .andExpect(jsonPath("$.dataPoints[0].attendanceCount").value(2));
        }
        send(get("/admin/analytics/trends").param("from", "2032-03-03").param("to", "2032-03-03"), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.dataPoints").isEmpty());
        send(get("/admin/analytics/top-performers").param("from", "2032-03-03").param("to", "2032-03-03"), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.topClasses").isEmpty())
                .andExpect(jsonPath("$.topTrainers").isEmpty());
    }


    @Test
    void overviewCalculatesAttendanceFromPresentAndAbsentClassAndPtBookings() throws Exception {
        int previousPresent = countAttendance("PRESENT");
        int previousAbsent = countAttendance("ABSENT");
        classBooking(member, enrollment, "COMPLETED");
        classBooking(otherMember, otherEnrollment, "CONFIRMED");
        long pt = personalBooking(member, enrollment, "NO_SHOW");
        jdbc.update("UPDATE pt_bookings SET attendance_status = 'ABSENT' WHERE id = ?", pt);

        double expected = 100.0 * (previousPresent + 1) / (previousPresent + previousAbsent + 2);
        send(get("/admin/analytics/overview"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attendanceRate").value(org.hamcrest.Matchers.closeTo(expected, 0.00001)));
    }

    private int countAttendance(String status) {
        return jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM class_bookings WHERE attendance_status = ?)
                     + (SELECT count(*) FROM pt_bookings WHERE attendance_status = ?)
                """, Integer.class, status, status);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Actor actor, String body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request.with(user(actor.email()).roles(actor.role())));
    }

    private String noteBody(Actor actor, String content) {
        return "{\"memberId\":%d,\"content\":\"%s\"}".formatted(actor.id(), content);
    }

    private String reviewBody(String field, long booking) {
        return "{\"%s\":%d,\"rating\":5,\"comment\":\"Good training\"}".formatted(field, booking);
    }

    private Actor actor(String name, String role) {
        String email = fixture + "-" + name + "@example.test";
        long id = insert("""
                INSERT INTO users(email, password, full_name, role, status, created_at, updated_at)
                VALUES (?, 'unused-test-password', ?, ?, 'ACTIVE', now(), now()) RETURNING id
                """, email, name, role);
        return new Actor(id, email, role);
    }

    private long enrollment(Actor actor, long plan) {
        return insert("""
                INSERT INTO member_packages(start_date, end_date, sessions_remaining, status, member_id, package_id)
                VALUES (current_date, current_date + 30, 5, 'ACTIVE', ?, ?) RETURNING id
                """, actor.id(), plan);
    }

    private long classBooking(Actor actor, long memberPackage, String bookingStatus) {
        jdbc.update("UPDATE gym_classes SET current_count = current_count + 1 WHERE id = ?", classId);
        jdbc.update("UPDATE member_packages SET sessions_remaining = sessions_remaining - 1 WHERE id = ?", memberPackage);
        return insert("""
                INSERT INTO class_bookings(booked_at, attendance_status, status, member_id, member_package_id, gym_class_id)
                VALUES (now(), ?, ?, ?, ?, ?) RETURNING id
                """, "COMPLETED".equals(bookingStatus) ? "PRESENT" : "NOT_MARKED",
                bookingStatus, actor.id(), memberPackage, classId);
    }

    private long personalBooking(Actor actor, long memberPackage, String bookingStatus) {
        long slot = insert("""
                INSERT INTO trainer_time_slots(start_time, end_time, status, trainer_id)
                VALUES (localtimestamp + interval '5 days', localtimestamp + interval '5 days 1 hour',
                    'BOOKED', ?) RETURNING id
                """, trainer.id());
        return insert("""
                INSERT INTO pt_bookings(session_note, status, attendance_status, booked_at, member_id, trainer_id,
                    trainer_time_slot_id, member_package_id)
                VALUES ('QA training', ?, 'NOT_MARKED', now(), ?, ?, ?, ?) RETURNING id
                """, bookingStatus, actor.id(), trainer.id(), slot, memberPackage);
    }

    private void moveClassTo(LocalDateTime start) {
        jdbc.update("UPDATE gym_classes SET start_time = ?, end_time = ? WHERE id = ?",
                start, start.plusHours(1), classId);
    }

    private void movePtTo(long booking, LocalDateTime start) {
        jdbc.update("""
                UPDATE trainer_time_slots SET start_time = ?, end_time = ?
                WHERE id = (SELECT trainer_time_slot_id FROM pt_bookings WHERE id = ?)
                """, start, start.plusHours(1), booking);
    }

    private String ptSlotStatus(long booking) {
        return jdbc.queryForObject("""
                SELECT slot.status FROM trainer_time_slots slot
                JOIN pt_bookings booking ON booking.trainer_time_slot_id = slot.id WHERE booking.id = ?
                """, String.class, booking);
    }

    private int remaining(long memberPackage) {
        return jdbc.queryForObject("SELECT sessions_remaining FROM member_packages WHERE id = ?", Integer.class, memberPackage);
    }

    private long insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private record Actor(long id, String email, String role) {}
}
