package com.gym.gym_booking;

import com.gym.gym_booking.dto.class_booking.ClassBookingCreateRequestDTO;
import com.gym.gym_booking.dto.pt_booking.PTBookingCreateRequestDTO;
import com.gym.gym_booking.dto.trainer_time_slot.TrainerTimeSlotRequestDTO;
import com.gym.gym_booking.dto.trainer_time_slot.TrainerTimeSlotUpdateRequestDTO;
import com.gym.gym_booking.service.ClassBookingService;
import com.gym.gym_booking.service.GymClassService;
import com.gym.gym_booking.service.PTBookingService;
import com.gym.gym_booking.service.TrainerTimeSlotService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class BookingConcurrencyTests {

    @Autowired
    private ClassBookingService classBookings;
    @Autowired
    private GymClassService gymClasses;
    @Autowired
    private PTBookingService ptBookings;
    @Autowired
    private TrainerTimeSlotService trainerTimeSlots;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transactions;

    private final String fixture = "booking-qa-" + UUID.randomUUID();
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> classIds = new ArrayList<>();
    private long trainerId;
    private long classTypeId;
    private long roomId;
    private long packageId;

    @BeforeEach
    void createFixtures() {
        trainerId = createUser(trainerEmail(), "TRAINER");
        classTypeId = insert("""
                INSERT INTO class_types (name, is_active) VALUES (?, true) RETURNING id
                """, fixture);
        roomId = insert("""
                INSERT INTO rooms (name, capacity, status) VALUES (?, 10, 'ACTIVE') RETURNING id
                """, fixture);
        packageId = insert("""
                INSERT INTO packages (name, price, duration_days, session_count, is_active)
                VALUES (?, 100, 30, 5, true) RETURNING id
                """, fixture);
    }

    @AfterEach
    void removeFixtures() {
        for (Long id : classIds) {
            jdbc.update("DELETE FROM class_bookings WHERE gym_class_id = ?", id);
            jdbc.update("DELETE FROM gym_classes WHERE id = ?", id);
        }
        jdbc.update("""
                DELETE FROM pt_bookings WHERE trainer_time_slot_id IN
                    (SELECT id FROM trainer_time_slots WHERE trainer_id = ?)
                """, trainerId);
        jdbc.update("DELETE FROM trainer_time_slots WHERE trainer_id = ?", trainerId);
        for (Long id : userIds) {
            jdbc.update("DELETE FROM notifications WHERE user_id = ?", id);
            jdbc.update("DELETE FROM member_packages WHERE member_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM packages WHERE id = ?", packageId);
        jdbc.update("DELETE FROM rooms WHERE id = ?", roomId);
        jdbc.update("DELETE FROM class_types WHERE id = ?", classTypeId);
    }

    @Test
    void twoMembersCannotTakeTheLastClassSeat() throws Exception {
        Member first = createMember(2);
        Member second = createMember(2);
        long group = createClass(1);

        List<String> results = runTogether("gym_classes", group,
                () -> bookClass(first, group, first.packageId()),
                () -> bookClass(second, group, second.packageId()));

        assertThat(results).containsExactlyInAnyOrder("accepted", "Gym class is not available for booking");
        assertThat(number("SELECT count(*) FROM class_bookings WHERE gym_class_id = ?", group)).isEqualTo(1);
        assertThat(number("SELECT current_count FROM gym_classes WHERE id = ?", group)).isEqualTo(1);
        assertThat(remaining(first) + remaining(second)).isEqualTo(3);
    }

    @Test
    void twoMembersCannotReserveTheSamePersonalTrainingSlot() throws Exception {
        Member first = createMember(2);
        Member second = createMember(2);
        long slot = createSlot();

        List<String> results = runTogether("trainer_time_slots", slot,
                () -> bookPt(first, slot, first.packageId()),
                () -> bookPt(second, slot, second.packageId()));

        assertThat(results).containsExactlyInAnyOrder("accepted", "Trainer time slot is not available");
        assertThat(number("SELECT count(*) FROM pt_bookings WHERE trainer_time_slot_id = ?", slot)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM trainer_time_slots WHERE id = ?", String.class, slot))
                .isEqualTo("BOOKED");
        assertThat(remaining(first) + remaining(second)).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void simultaneousPersonalTrainingSlotCreatesRejectOverlapAndAllowAdjacentSlots(boolean overlapping) throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(7).withNano(0);
        LocalDateTime secondStart = start.plusMinutes(overlapping ? 30 : 60);

        List<String> results = runTogether("users", trainerId, true,
                () -> schedulePtSlot(start),
                () -> schedulePtSlot(secondStart));

        assertThat(results).containsExactlyInAnyOrder("accepted",
                overlapping ? "Time slot overlaps with another slot" : "accepted");
        assertThat(number("SELECT count(*) FROM trainer_time_slots WHERE trainer_id = ?", trainerId))
                .isEqualTo(overlapping ? 1 : 2);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void creatingAPersonalTrainingSlotCannotRaceWithMovingOrActivatingAnotherSlot(boolean activating) throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(8).withNano(0);
        long existing = activating ? createSlot(start, "INACTIVE") : createSlot();
        var update = new TrainerTimeSlotUpdateRequestDTO();
        update.setStartTime(start);
        update.setEndTime(start.plusHours(1));

        List<String> results = runTogether("users", trainerId,
                () -> schedulePtSlot(start),
                () -> asUser(trainerEmail(), () -> activating
                        ? trainerTimeSlots.activateTimeSlot(existing)
                        : trainerTimeSlots.updateTimeSlot(existing, update)));

        assertThat(results).filteredOn("accepted"::equals).hasSize(1);
        assertThat(results.get(0)).isIn("accepted", "Time slot overlaps with another slot");
        assertThat(results.get(1)).isIn("accepted", activating
                ? "Time slot overlaps with another active slot"
                : "Time slot overlaps with another slot");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM trainer_time_slots
                WHERE trainer_id = ? AND status <> 'INACTIVE' AND start_time = ?
                """, Integer.class, trainerId, start)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void classAndPersonalTrainingCannotSpendTheSameLastPackageSession(boolean choosePackageExplicitly) throws Exception {
        Member member = createMember(1);
        long group = createClass(4);
        long slot = createSlot();
        Long selectedPackage = choosePackageExplicitly ? member.packageId() : null;

        List<String> results = runTogether("member_packages", member.packageId(),
                () -> bookClass(member, group, selectedPackage),
                () -> bookPt(member, slot, selectedPackage));

        assertThat(results).containsExactlyInAnyOrder("accepted", choosePackageExplicitly
                ? "Member package has no remaining sessions"
                : "No eligible member package available");
        assertThat(remaining(member)).isZero();
        int classCount = number("SELECT count(*) FROM class_bookings WHERE gym_class_id = ?", group);
        int ptCount = number("SELECT count(*) FROM pt_bookings WHERE trainer_time_slot_id = ?", slot);
        assertThat(classCount + ptCount).isEqualTo(1);
        assertThat(number("SELECT current_count FROM gym_classes WHERE id = ?", group)).isEqualTo(classCount);
        assertThat(jdbc.queryForObject("SELECT status FROM trainer_time_slots WHERE id = ?", String.class, slot))
                .isEqualTo(ptCount == 1 ? "BOOKED" : "AVAILABLE");
    }

    @Test
    void concurrentCancellationReturnsTheClassSessionOnlyOnce() throws Exception {
        Member member = createMember(1);
        long group = createClass(1);
        long booking = bookClass(member, group, member.packageId());

        List<String> results = runTogether("gym_classes", group,
                () -> asMember(member, () -> classBookings.cancelBooking(booking, "Change of plans")),
                () -> asMember(member, () -> classBookings.cancelBooking(booking, "Change of plans")));

        assertThat(results).containsExactlyInAnyOrder("accepted", "Only CONFIRMED booking can be cancelled");
        assertThat(remaining(member)).isEqualTo(1);
        assertThat(number("SELECT current_count FROM gym_classes WHERE id = ?", group)).isZero();
    }


    @Test
    void bookingAndAdminCancellationLeaveNoOutstandingSeatOrCharge() throws Exception {
        Member member = createMember(1);
        long group = createClass(1);

        List<String> results = runTogether("gym_classes", group,
                () -> bookClass(member, group, member.packageId()),
                () -> gymClasses.cancelClass(group, "QA class cancellation"));

        assertThat(results).contains("accepted")
                .allMatch(value -> value.equals("accepted") || value.equals("Gym class is not available for booking"));
        assertThat(jdbc.queryForObject("SELECT status FROM gym_classes WHERE id = ?", String.class, group))
                .isEqualTo("CANCELLED");
        assertThat(number("SELECT count(*) FROM class_bookings WHERE gym_class_id = ? AND status = 'CONFIRMED'", group))
                .isZero();
        assertThat(number("SELECT current_count FROM gym_classes WHERE id = ?", group)).isZero();
        assertThat(remaining(member)).isEqualTo(1);
    }


    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void simultaneousClassCreatesCannotShareATrainerOrRoom(boolean sameTrainer) throws Exception {
        String adminEmail = fixture + "-admin@example.test";
        createUser(adminEmail, "ADMIN");
        long secondTrainer = sameTrainer ? trainerId : createUser(fixture + "-second-trainer@example.test", "TRAINER");
        long secondRoom = sameTrainer
                ? insert("INSERT INTO rooms (name, capacity, status) VALUES (?, 10, 'ACTIVE') RETURNING id", fixture + "-other")
                : roomId;
        LocalDateTime start = LocalDateTime.now().plusDays(7).withNano(0);
        try {
            List<String> results = runTogether(sameTrainer ? "users" : "rooms", sameTrainer ? trainerId : roomId, true,
                    () -> scheduleClass(adminEmail, trainerId, roomId, start),
                    () -> scheduleClass(adminEmail, secondTrainer, secondRoom, start));
            assertThat(results).containsExactlyInAnyOrder("accepted", sameTrainer
                    ? "Trainer already has another class at this time"
                    : "Room is already occupied at this time");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM gym_classes WHERE title = ?", Integer.class, fixture))
                    .isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM gym_classes WHERE title = ?", fixture);
            if (sameTrainer) {
                jdbc.update("DELETE FROM rooms WHERE id = ?", secondRoom);
            }
        }
    }


    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void creatingAClassCannotRaceWithMovingOrRestoringAnotherClass(boolean restoring) throws Exception {
        String adminEmail = fixture + "-admin@example.test";
        createUser(adminEmail, "ADMIN");
        long existing = createClass(5);
        LocalDateTime start = LocalDateTime.now().plusDays(8).withNano(0);
        var update = new com.gym.gym_booking.dto.gym_class.GymClassUpdateRequestDTO();
        update.setStartTime(start);
        update.setEndTime(start.plusHours(1));
        if (restoring) {
            jdbc.update("UPDATE gym_classes SET status = 'CANCELLED', start_time = ?, end_time = ? WHERE id = ?",
                    start, start.plusHours(1), existing);
        }
        try {
            List<String> results = runTogether("users", trainerId,
                    () -> scheduleClass(adminEmail, trainerId, roomId, start),
                    () -> restoring ? gymClasses.restoreClass(existing) : gymClasses.updateClass(existing, update));
            assertThat(results).containsExactlyInAnyOrder("accepted", "Trainer already has another class at this time");
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM gym_classes
                    WHERE trainer_id = ? AND start_time = ? AND status <> 'CANCELLED'
                    """, Integer.class, trainerId, start)).isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM gym_classes WHERE title = ? AND id <> ?", fixture, existing);
        }
    }

    private Object scheduleClass(String email, long trainer, long room, LocalDateTime start) {
        var request = new com.gym.gym_booking.dto.gym_class.GymClassRequestDTO();
        request.setTitle(fixture);
        request.setClassTypeId(classTypeId);
        request.setTrainerId(trainer);
        request.setRoomId(room);
        request.setMaxCapacity(5);
        request.setStartTime(start);
        request.setEndTime(start.plusHours(1));
        return asUser(email, () -> gymClasses.createClass(request));
    }

    private Object schedulePtSlot(LocalDateTime start) {
        var request = new TrainerTimeSlotRequestDTO();
        request.setStartTime(start);
        request.setEndTime(start.plusHours(1));
        return asUser(trainerEmail(), () -> trainerTimeSlots.createTimeSlot(request));
    }

    private String trainerEmail() {
        return fixture + "-trainer@example.test";
    }

    private List<String> runTogether(String table, long id, Supplier<?> first, Supplier<?> second) throws Exception {
        return runTogether(table, id, false, first, second);
    }

    private List<String> runTogether(String table, long id, boolean blockForeignKeys, Supplier<?> first,
            Supplier<?> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Future<String>> results = new ArrayList<>(2);
        try {
            transactions.executeWithoutResult(status -> {
                // Park both transactions on the same fixture row until they reach the contention point.
                String lock = blockForeignKeys ? " FOR UPDATE" : " FOR NO KEY UPDATE";
                jdbc.queryForObject("SELECT id FROM " + table + " WHERE id = ?" + lock, Long.class, id);
                results.add(executor.submit(() -> attempt(first)));
                results.add(executor.submit(() -> attempt(second)));
                long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
                while (System.nanoTime() < deadline) {
                    jdbc.execute("SELECT pg_stat_clear_snapshot()");
                    int blocked = jdbc.queryForObject("""
                            SELECT count(*) FROM pg_stat_activity
                            WHERE application_name = ? AND wait_event_type = 'Lock'
                            """, Integer.class, fixture);
                    if (blocked == 2) {
                        return;
                    }
                    if (results.stream().anyMatch(Future::isDone)) {
                        throw new AssertionError("A booking transaction ended before reaching the shared row");
                    }
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(interrupted);
                    }
                }
                throw new AssertionError("Both booking transactions should contend for the same row");
            });

            return List.of(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private String attempt(Supplier<?> operation) {
        try {
            transactions.executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT set_config('application_name', ?, true)", String.class, fixture);
                operation.get();
            });
            return "accepted";
        } catch (RuntimeException rejected) {
            return rejected.getMessage();
        }
    }

    private long bookClass(Member member, long group, Long selectedPackage) {
        var request = new ClassBookingCreateRequestDTO();
        request.setGymClassId(group);
        request.setMemberPackageId(selectedPackage);
        return asMember(member, () -> classBookings.createBooking(request)).getId();
    }

    private long bookPt(Member member, long slot, Long selectedPackage) {
        var request = new PTBookingCreateRequestDTO();
        request.setTrainerTimeSlotId(slot);
        request.setMemberPackageId(selectedPackage);
        request.setSessionNote("Personal training QA");
        return asMember(member, () -> ptBookings.createBooking(request)).getId();
    }

    private <T> T asMember(Member member, Supplier<T> action) {
        return asUser(member.email(), action);
    }

    private <T> T asUser(String email, Supplier<T> action) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(email, null, List.of()));
        try {
            return action.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Member createMember(int sessions) {
        String email = fixture + "-" + userIds.size() + "@example.test";
        long memberId = createUser(email, "MEMBER");
        long memberPackageId = insert("""
                INSERT INTO member_packages (start_date, end_date, sessions_remaining, status, member_id, package_id)
                VALUES (?, ?, ?, 'ACTIVE', ?, ?) RETURNING id
                """, LocalDate.now().minusDays(1), LocalDate.now().plusDays(30), sessions, memberId, packageId);
        return new Member(email, memberPackageId);
    }

    private long createUser(String email, String role) {
        long id = insert("""
                INSERT INTO users (email, password, full_name, role, status, created_at, updated_at)
                VALUES (?, 'test-authentication-unused', 'Booking QA', ?, 'ACTIVE', now(), now()) RETURNING id
                """, email, role);
        userIds.add(id);
        return id;
    }

    private long createClass(int capacity) {
        LocalDateTime starts = LocalDateTime.now().plusDays(3);
        long id = insert("""
                INSERT INTO gym_classes
                (title, max_capacity, current_count, start_time, end_time, status, class_type_id, trainer_id, room_id, created_by)
                VALUES (?, ?, 0, ?, ?, 'SCHEDULED', ?, ?, ?, ?) RETURNING id
                """, fixture, capacity, starts, starts.plusHours(1), classTypeId, trainerId, roomId, trainerId);
        classIds.add(id);
        return id;
    }

    private long createSlot() {
        return createSlot(LocalDateTime.now().plusDays(4), "AVAILABLE");
    }

    private long createSlot(LocalDateTime start, String status) {
        return insert("""
                INSERT INTO trainer_time_slots (start_time, end_time, status, trainer_id)
                VALUES (?, ?, ?, ?) RETURNING id
                """, start, start.plusHours(1), status, trainerId);
    }

    private long insert(String sql, Object... values) {
        return jdbc.queryForObject(sql, Long.class, values);
    }

    private int number(String sql, long id) {
        return jdbc.queryForObject(sql, Integer.class, id);
    }

    private int remaining(Member member) {
        return number("SELECT sessions_remaining FROM member_packages WHERE id = ?", member.packageId());
    }

    private record Member(String email, long packageId) {}
}
