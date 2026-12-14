package com.gym.gym_booking;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ApiContractAlignmentTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    private final String fixture = "contract-qa-" + UUID.randomUUID();
    private Actor admin;
    private Actor trainer;
    private Actor otherTrainer;
    private Actor member;
    private long activePackageId;
    private long inactivePackageId;
    private long enrollmentId;
    private long classId;

    @BeforeEach
    void createFixtures() {
        admin = actor("admin", "ADMIN");
        trainer = actor("trainer", "TRAINER");
        otherTrainer = actor("other-trainer", "TRAINER");
        member = actor("member", "MEMBER");

        activePackageId = insert("""
                INSERT INTO packages(name, description, price, duration_days, session_count, is_active)
                VALUES (?, 'Active test package', 1500000, 30, 10, true) RETURNING id
                """, fixture + "-pkg");
        inactivePackageId = insert("""
                INSERT INTO packages(name, description, price, duration_days, session_count, is_active)
                VALUES (?, 'Inactive test package', 500000, 15, 5, false) RETURNING id
                """, fixture + "-inactive-pkg");

        enrollmentId = insert("""
                INSERT INTO member_packages(start_date, end_date, sessions_remaining, status, member_id, package_id)
                VALUES (current_date, current_date + 30, 10, 'ACTIVE', ?, ?) RETURNING id
                """, member.id(), activePackageId);

        long classTypeId = insert(
                "INSERT INTO class_types(name, description, is_active) VALUES (?, 'Test type', true) RETURNING id",
                fixture + "-type");
        long roomId = insert(
                "INSERT INTO rooms(name, capacity, status) VALUES (?, 20, 'ACTIVE') RETURNING id",
                fixture + "-room");
        classId = insert("""
                INSERT INTO gym_classes(title, max_capacity, current_count, start_time, end_time,
                    status, class_type_id, trainer_id, room_id, created_by)
                VALUES (?, 10, 1, localtimestamp + interval '3 days', localtimestamp + interval '3 days 1 hour',
                    'SCHEDULED', ?, ?, ?, ?) RETURNING id
                """, fixture + "-class", classTypeId, trainer.id(), roomId, admin.id());
    }

    @Test
    void postMemberPackagesCreatesActivePackageAndReturnsContractFields() throws Exception {
        LocalDate today = LocalDate.now();
        String body = """
                {"packageId":%d,"paymentMethod":"MOCK"}
                """.formatted(activePackageId);

        send(post("/member-packages"), member, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberPackageId").isNumber())
                .andExpect(jsonPath("$.packageId").value(activePackageId))
                .andExpect(jsonPath("$.startDate").value(today.toString()))
                .andExpect(jsonPath("$.endDate").value(today.plusDays(30).toString()))
                .andExpect(jsonPath("$.sessionsRemaining").value(10))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.transactionCode").value(startsWith("TXN-")));

        // Unauthenticated rejected with 401
        mvc.perform(post("/member-packages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());

        // Non-member rejected with 403
        send(post("/member-packages"), admin, body)
                .andExpect(status().isForbidden());

        // Missing paymentMethod rejected cleanly with 400
        String missingPaymentMethod = """
                {"packageId":%d}
                """.formatted(activePackageId);
        send(post("/member-packages"), member, missingPaymentMethod)
                .andExpect(status().isBadRequest());

        // Inactive package rejected cleanly with 400
        String inactiveBody = """
                {"packageId":%d,"paymentMethod":"MOCK"}
                """.formatted(inactivePackageId);
        send(post("/member-packages"), member, inactiveBody)
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsupportedHttpMethodReturns405WithStandardErrorBody() throws Exception {
        send(delete("/member-packages/me"), member, null)
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("GET")))
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.error").value("Method Not Allowed"))
                .andExpect(jsonPath("$.path").value("/member-packages/me"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void patchPtBookingConfirmAndApproveBothConfirmBooking() throws Exception {
        long firstBooking = pendingPtBooking(trainer.id(), 4);
        long secondBooking = pendingPtBooking(trainer.id(), 6);

        // Unauthenticated -> 401
        mvc.perform(patch("/pt-bookings/{id}/confirm", firstBooking))
                .andExpect(status().isUnauthorized());

        // Wrong roles (MEMBER, ADMIN) -> 403
        send(patch("/pt-bookings/{id}/confirm", firstBooking), member, null)
                .andExpect(status().isForbidden());
        send(patch("/pt-bookings/{id}/confirm", firstBooking), admin, null)
                .andExpect(status().isForbidden());

        // Another trainer -> 400
        send(patch("/pt-bookings/{id}/confirm", firstBooking), otherTrainer, null)
                .andExpect(status().isBadRequest());

        send(patch("/pt-bookings/{id}/confirm", firstBooking), trainer, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstBooking))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        send(patch("/pt-bookings/{id}/approve", secondBooking), trainer, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondBooking))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void getReviewByIdRespectsVisibilityAndAdminEmailRules() throws Exception {
        long completedClassBookingId = insert("""
                INSERT INTO class_bookings(booked_at, attendance_status, status, member_id, member_package_id, gym_class_id)
                VALUES (now(), 'PRESENT', 'COMPLETED', ?, ?, ?) RETURNING id
                """, member.id(), enrollmentId, classId);
        long visibleReviewId = insert("""
                INSERT INTO reviews(rating, comment, hidden, created_at, member_id, class_booking_id)
                VALUES (5, 'Great class', false, now(), ?, ?) RETURNING id
                """, member.id(), completedClassBookingId);

        long completedPtSlotId = insert("""
                INSERT INTO trainer_time_slots(start_time, end_time, status, trainer_id)
                VALUES (localtimestamp - interval '2 days', localtimestamp - interval '2 days' + interval '1 hour',
                    'BOOKED', ?) RETURNING id
                """, trainer.id());
        long completedPtBookingId = insert("""
                INSERT INTO pt_bookings(session_note, status, attendance_status, booked_at, member_id, trainer_id,
                    trainer_time_slot_id, member_package_id)
                VALUES ('Completed PT', 'COMPLETED', 'PRESENT', now(), ?, ?, ?, ?) RETURNING id
                """, member.id(), trainer.id(), completedPtSlotId, enrollmentId);
        long hiddenReviewId = insert("""
                INSERT INTO reviews(rating, comment, hidden, created_at, member_id, pt_booking_id)
                VALUES (4, 'Hidden review', true, now(), ?, ?) RETURNING id
                """, member.id(), completedPtBookingId);

        // Public access to visible review: 200 OK without memberEmail
        mvc.perform(get("/reviews/{id}", visibleReviewId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(visibleReviewId))
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.comment").value("Great class"))
                .andExpect(jsonPath("$.hidden").value(false))
                .andExpect(jsonPath("$.targetType").value("CLASS"))
                .andExpect(jsonPath("$.targetName").value(fixture + "-class"))
                .andExpect(jsonPath("$.memberName").value("member"))
                .andExpect(jsonPath("$.memberEmail").doesNotHaveJsonPath());

        // Non-numeric id: 400 with safe message (no Java class names)
        mvc.perform(get("/reviews/not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message", not(containsString("java.lang."))));

        // Missing review: 404
        mvc.perform(get("/reviews/{id}", 999_999_999L))
                .andExpect(status().isNotFound());

        // Hidden review when unauthenticated: 404
        mvc.perform(get("/reviews/{id}", hiddenReviewId))
                .andExpect(status().isNotFound());

        // Hidden review when authenticated as MEMBER or TRAINER: 404
        send(get("/reviews/{id}", hiddenReviewId), member, null)
                .andExpect(status().isNotFound());
        send(get("/reviews/{id}", hiddenReviewId), trainer, null)
                .andExpect(status().isNotFound());

        // Hidden review when authenticated as ADMIN: 200 OK with memberEmail
        send(get("/reviews/{id}", hiddenReviewId), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(hiddenReviewId))
                .andExpect(jsonPath("$.hidden").value(true))
                .andExpect(jsonPath("$.targetType").value("PT"))
                .andExpect(jsonPath("$.memberEmail").value(member.email()));
    }

    @Test
    void adminPackagesAcceptBothIsActiveAndActive() throws Exception {
        String createWithIsActive = """
                {
                  "name": "%s-pkg-is-active",
                  "description": "Created via isActive",
                  "price": 1200000,
                  "durationDays": 60,
                  "sessionCount": 12,
                  "isActive": true
                }
                """.formatted(fixture);
        MvcResult firstCreated = send(post("/admin/packages"), admin, createWithIsActive)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        long firstId = extractId(firstCreated);

        send(patch("/admin/packages/{id}", firstId), admin, "{\"isActive\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        String createWithActive = """
                {
                  "name": "%s-pkg-active",
                  "description": "Created via active",
                  "price": 900000,
                  "durationDays": 30,
                  "sessionCount": 8,
                  "active": true
                }
                """.formatted(fixture);
        MvcResult secondCreated = send(post("/admin/packages"), admin, createWithActive)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        long secondId = extractId(secondCreated);

        send(patch("/admin/packages/{id}", secondId), admin, "{\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void adminClassTypesAcceptBothIsActiveAndActive() throws Exception {
        String createWithIsActive = """
                {
                  "name": "%s-type-is-active",
                  "description": "Created via isActive",
                  "isActive": true
                }
                """.formatted(fixture);
        MvcResult firstCreated = send(post("/admin/class-types"), admin, createWithIsActive)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        long firstId = extractId(firstCreated);

        send(patch("/admin/class-types/{id}", firstId), admin, "{\"isActive\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        String createWithActive = """
                {
                  "name": "%s-type-active",
                  "description": "Created via active",
                  "active": true
                }
                """.formatted(fixture);
        MvcResult secondCreated = send(post("/admin/class-types"), admin, createWithActive)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        long secondId = extractId(secondCreated);

        send(patch("/admin/class-types/{id}", secondId), admin, "{\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void postPtBookingsAcceptsTimeSlotIdOptionalTrainerIdAndLegacyField() throws Exception {
        long slot1 = availableSlot(trainer.id(), 10);
        long slot2 = availableSlot(trainer.id(), 12);
        long slot3 = availableSlot(trainer.id(), 14);
        long slot4 = availableSlot(trainer.id(), 16);

        // Contract payload: timeSlotId + matching trainerId
        String contractWithTrainer = """
                {
                  "trainerId": %d,
                  "timeSlotId": %d,
                  "memberPackageId": %d,
                  "sessionNote": "Strength training"
                }
                """.formatted(trainer.id(), slot1, enrollmentId);
        send(post("/pt-bookings"), member, contractWithTrainer)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.trainerId").value(trainer.id()));

        // Contract payload: timeSlotId without trainerId
        String contractWithoutTrainer = """
                {
                  "timeSlotId": %d,
                  "memberPackageId": %d,
                  "sessionNote": "Cardio focus"
                }
                """.formatted(slot2, enrollmentId);
        send(post("/pt-bookings"), member, contractWithoutTrainer)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.trainerId").value(trainer.id()));

        // Mismatched trainerId -> 400 Bad Request
        String mismatchedTrainer = """
                {
                  "trainerId": %d,
                  "timeSlotId": %d,
                  "memberPackageId": %d,
                  "sessionNote": "Wrong trainer test"
                }
                """.formatted(otherTrainer.id(), slot3, enrollmentId);
        send(post("/pt-bookings"), member, mismatchedTrainer)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Time slot does not belong to the specified trainer")));

        // Legacy payload: trainerTimeSlotId still works
        String legacyPayload = """
                {
                  "trainerTimeSlotId": %d,
                  "memberPackageId": %d,
                  "sessionNote": "Legacy booking"
                }
                """.formatted(slot4, enrollmentId);
        send(post("/pt-bookings"), member, legacyPayload)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.trainerId").value(trainer.id()));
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

    private long availableSlot(long trainerId, int daysAhead) {
        return insert("""
                INSERT INTO trainer_time_slots(start_time, end_time, status, trainer_id)
                VALUES (localtimestamp + make_interval(days => ?),
                        localtimestamp + make_interval(days => ?, hours => 1),
                        'AVAILABLE', ?) RETURNING id
                """, daysAhead, daysAhead, trainerId);
    }

    private long pendingPtBooking(long trainerId, int daysAhead) {
        long slotId = insert("""
                INSERT INTO trainer_time_slots(start_time, end_time, status, trainer_id)
                VALUES (localtimestamp + make_interval(days => ?),
                        localtimestamp + make_interval(days => ?, hours => 1),
                        'BOOKED', ?) RETURNING id
                """, daysAhead, daysAhead, trainerId);
        return insert("""
                INSERT INTO pt_bookings(session_note, status, attendance_status, booked_at, member_id, trainer_id,
                    trainer_time_slot_id, member_package_id)
                VALUES ('Confirm QA', 'PENDING', 'NOT_MARKED', now(), ?, ?, ?, ?) RETURNING id
                """, member.id(), trainerId, slotId, enrollmentId);
    }

    private long extractId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get("id").asLong();
    }

    private long insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private record Actor(long id, String email, String role) {}
}
