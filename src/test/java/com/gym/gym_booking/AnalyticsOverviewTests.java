package com.gym.gym_booking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AnalyticsOverviewTests {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;

    private final String fixture = "overview-qa-" + UUID.randomUUID();
    private long admin;
    private long trainer;
    private long member;
    private long classType;
    private long room;
    private long plan;
    private long enrollment;

    @Test
    void overviewFiltersEachEventByItsDateAndKeepsAccountTotalsGlobal() throws Exception {
        createFixtures();
        LocalDate day = LocalDate.of(2000, 4, 2);
        LocalDateTime start = day.atStartOfDay();
        LocalDateTime farFuture = LocalDate.of(2999, 4, 2).atStartOfDay();

        long completed = gymClass(start, start.plusHours(1), "COMPLETED");
        long scheduled = gymClass(start.plusHours(2), start.plusHours(3), "SCHEDULED");
        gymClass(start.plusHours(23), start.plusHours(25), "FULL");
        gymClass(start.plusHours(4), start.plusHours(5), "CANCELLED");
        long outside = gymClass(start.plusDays(1), start.plusDays(1).plusHours(1), "SCHEDULED");
        long future = gymClass(farFuture, farFuture.plusHours(1), "SCHEDULED");
        gymClass(farFuture.plusHours(2), farFuture.plusHours(3), "COMPLETED");

        classBooking(completed, "COMPLETED", "PRESENT");
        classBooking(scheduled, "CONFIRMED", "NOT_MARKED");
        classBooking(outside, "NO_SHOW", "ABSENT");
        classBooking(future, "CONFIRMED", "NOT_MARKED");
        ptBooking(start.plusHours(23), "NO_SHOW", "ABSENT");
        ptBooking(start.plusHours(21), "CONFIRMED", "NOT_MARKED");
        ptBooking(start.plusDays(1), "COMPLETED", "PRESENT");

        transaction("settled", 100, "SUCCESS", start.minusDays(1), start.plusHours(23));
        transaction("legacy", 25, "SUCCESS", start, null);
        transaction("failed", 10, "FAILED", start, start.plusHours(1));
        transaction("next-day", 50, "SUCCESS", start, start.plusDays(1));
        transaction("future", 75, "SUCCESS", start, farFuture);

        long members = accounts("MEMBER");
        long trainers = accounts("TRAINER");
        overview(request().param("from", day.toString()).param("to", day.toString()), members, trainers)
                .andExpect(jsonPath("$.totalClassesConducted").value(3))
                .andExpect(jsonPath("$.totalMockRevenue").value(125))
                .andExpect(jsonPath("$.attendanceRate").value(50.0))
                .andExpect(jsonPath("$.activeBookingsCount").value(2));

        overview(request().param("to", day.toString()), members, trainers)
                .andExpect(jsonPath("$.totalClassesConducted").value(3))
                .andExpect(jsonPath("$.totalMockRevenue").value(125))
                .andExpect(jsonPath("$.attendanceRate").value(50.0))
                .andExpect(jsonPath("$.activeBookingsCount").value(2));

        overview(request().param("from", farFuture.toLocalDate().toString()), members, trainers)
                .andExpect(jsonPath("$.totalClassesConducted").value(0))
                .andExpect(jsonPath("$.totalMockRevenue").value(75))
                .andExpect(jsonPath("$.attendanceRate").value(0.0))
                .andExpect(jsonPath("$.activeBookingsCount").value(1));

        String emptyDay = day.minusDays(1).toString();
        overview(request().param("from", emptyDay).param("to", emptyDay), members, trainers)
                .andExpect(jsonPath("$.totalClassesConducted").value(0))
                .andExpect(jsonPath("$.totalMockRevenue").value(0))
                .andExpect(jsonPath("$.attendanceRate").value(0.0))
                .andExpect(jsonPath("$.activeBookingsCount").value(0));
    }

    @Test
    void ongoingClassDoesNotChangeConductedCount() throws Exception {
        createFixtures();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime start = now.minusHours(1);
        String day = start.toLocalDate().toString();
        long conducted = jdbc.queryForObject("""
                SELECT COUNT(*) FROM gym_classes
                WHERE status <> 'CANCELLED' AND start_time >= ? AND start_time < ? AND end_time <= ?
                """, Long.class, start.toLocalDate().atStartOfDay(),
                start.toLocalDate().plusDays(1).atStartOfDay(), now);
        gymClass(start, now.plusHours(1), "SCHEDULED");

        overview(request().param("from", day).param("to", day), accounts("MEMBER"), accounts("TRAINER"))
                .andExpect(jsonPath("$.totalClassesConducted").value(conducted));
    }

    @Test
    void overviewRejectsReversedAndMalformedDates() throws Exception {
        mvc.perform(request().param("from", "2000-04-03").param("to", "2000-04-02"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Start date must be on or before end date"));
        mvc.perform(request().param("from", "invalid"))
                .andExpect(status().isBadRequest());
    }

    private void createFixtures() {
        admin = account("ADMIN");
        trainer = account("TRAINER");
        member = account("MEMBER");
        classType = insert("INSERT INTO class_types(name, is_active) VALUES (?, true) RETURNING id", fixture);
        room = insert("INSERT INTO rooms(name, capacity, status) VALUES (?, 20, 'ACTIVE') RETURNING id", fixture);
        plan = insert("""
                INSERT INTO packages(name, price, duration_days, session_count, is_active)
                VALUES (?, 100, 30, 5, true) RETURNING id
                """, fixture);
        enrollment = insert("""
                INSERT INTO member_packages(start_date, end_date, sessions_remaining, status, member_id, package_id)
                VALUES (current_date, current_date + 30, 5, 'ACTIVE', ?, ?) RETURNING id
                """, member, plan);
    }

    private long account(String role) {
        return insert("""
                INSERT INTO users(email, password, full_name, role, status, created_at, updated_at)
                VALUES (?, 'unused-test-password', ?, ?, 'ACTIVE', now(), now()) RETURNING id
                """, fixture + "-" + role + "@example.test", role, role);
    }

    private long gymClass(LocalDateTime start, LocalDateTime end, String status) {
        return insert("""
                INSERT INTO gym_classes(title, max_capacity, current_count, start_time, end_time,
                    status, class_type_id, trainer_id, room_id, created_by)
                VALUES (?, 5, 0, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, fixture, start, end, status, classType, trainer, room, admin);
    }

    private void classBooking(long gymClass, String status, String attendance) {
        jdbc.update("""
                INSERT INTO class_bookings(booked_at, attendance_status, status, member_id, member_package_id, gym_class_id)
                VALUES (now(), ?, ?, ?, ?, ?)
                """, attendance, status, member, enrollment, gymClass);
    }

    private void ptBooking(LocalDateTime start, String status, String attendance) {
        long slot = insert("""
                INSERT INTO trainer_time_slots(start_time, end_time, status, trainer_id)
                VALUES (?, ?, 'BOOKED', ?) RETURNING id
                """, start, start.plusHours(1), trainer);
        jdbc.update("""
                INSERT INTO pt_bookings(session_note, status, attendance_status, booked_at, member_id, trainer_id,
                    trainer_time_slot_id, member_package_id)
                VALUES ('QA overview', ?, ?, now(), ?, ?, ?, ?)
                """, status, attendance, member, trainer, slot, enrollment);
    }

    private void transaction(String suffix, int amount, String status, LocalDateTime created, LocalDateTime completed) {
        jdbc.update("""
                INSERT INTO transactions(member_id, package_id, amount, status, payment_method, transaction_code,
                    created_at, completed_at)
                VALUES (?, ?, ?, ?, 'MOCK', ?, ?, ?)
                """, member, plan, amount, status, fixture + "-" + suffix, created, completed);
    }

    private long accounts(String role) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE role = ?", Long.class, role);
    }

    private long insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private MockHttpServletRequestBuilder request() {
        return get("/admin/analytics/overview").with(user("qa").roles("ADMIN"));
    }

    private ResultActions overview(MockHttpServletRequestBuilder request, long members, long trainers) throws Exception {
        return mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMembers").value(members))
                .andExpect(jsonPath("$.totalTrainers").value(trainers));
    }
}
