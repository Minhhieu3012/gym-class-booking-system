package com.gym.gym_booking.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AnalyticsReportService {
    private static final String BOUNDS = "WITH bounds AS (SELECT CAST(? AS date) AS first_day, CAST(? AS date) AS last_day) ";
    private final JdbcTemplate jdbc;

    public AnalyticsReportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Overview overview(LocalDate from, LocalDate to) {
        validateRange(from, to);
        return jdbc.queryForObject(BOUNDS + """
                , booking_events AS (
                    SELECT b.status, b.attendance_status, c.start_time
                    FROM class_bookings b JOIN gym_classes c ON c.id = b.gym_class_id
                    UNION ALL
                    SELECT b.status, b.attendance_status, s.start_time
                    FROM pt_bookings b JOIN trainer_time_slots s ON s.id = b.trainer_time_slot_id
                ), booking_totals AS (
                    SELECT COUNT(*) FILTER (WHERE status = 'CONFIRMED') AS active_bookings,
                           COUNT(*) FILTER (WHERE attendance_status = 'PRESENT') AS present_bookings,
                           COUNT(*) FILTER (WHERE attendance_status IN ('PRESENT', 'ABSENT')) AS marked_bookings
                    FROM booking_events CROSS JOIN bounds d
                    WHERE (d.first_day IS NULL OR start_time >= d.first_day)
                      AND (d.last_day IS NULL OR start_time < d.last_day + 1)
                )
                SELECT (SELECT COUNT(*) FROM users WHERE role = 'MEMBER') AS members,
                       (SELECT COUNT(*) FROM users WHERE role = 'TRAINER') AS trainers,
                       (SELECT COUNT(*) FROM gym_classes c CROSS JOIN bounds d
                        WHERE c.status <> 'CANCELLED' AND c.end_time <= ?
                          AND (d.first_day IS NULL OR c.start_time >= d.first_day)
                          AND (d.last_day IS NULL OR c.start_time < d.last_day + 1)) AS conducted,
                       (SELECT COALESCE(SUM(amount), 0) FROM transactions t CROSS JOIN bounds d
                        WHERE t.status = 'SUCCESS'
                          AND (d.first_day IS NULL OR COALESCE(t.completed_at, t.created_at) >= d.first_day)
                          AND (d.last_day IS NULL OR COALESCE(t.completed_at, t.created_at) < d.last_day + 1)) AS revenue,
                       active_bookings, present_bookings, marked_bookings
                FROM booking_totals
                """, (row, n) -> {
                    long marked = row.getLong("marked_bookings");
                    double attendanceRate = marked == 0 ? 0.0 : 100.0 * row.getLong("present_bookings") / marked;
                    return new Overview(row.getLong("members"), row.getLong("trainers"), row.getLong("conducted"),
                            row.getBigDecimal("revenue"), attendanceRate, row.getLong("active_bookings"));
                }, from, to, LocalDateTime.now());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TopPerformers topPerformers(int limit, LocalDate from, LocalDate to) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Limit must be between 1 and 100");
        }
        validateRange(from, to);

        var classes = jdbc.query(BOUNDS + """
                , class_totals AS (
                    SELECT c.id, c.title, c.max_capacity, COUNT(b.id) AS booking_count
                    FROM gym_classes c CROSS JOIN bounds d
                    LEFT JOIN class_bookings b ON b.gym_class_id = c.id AND b.status IN ('CONFIRMED', 'COMPLETED', 'NO_SHOW')
                    WHERE c.status <> 'CANCELLED'
                      AND (d.first_day IS NULL OR c.start_time >= d.first_day)
                      AND (d.last_day IS NULL OR c.start_time < d.last_day + 1)
                    GROUP BY c.id, c.title, c.max_capacity
                )
                SELECT title, SUM(booking_count) AS booking_count,
                       COALESCE(ROUND(100.0 * SUM(booking_count) / NULLIF(SUM(max_capacity), 0), 2), 0) AS fill_rate
                FROM class_totals
                GROUP BY title
                HAVING SUM(booking_count) > 0
                ORDER BY booking_count DESC, title
                LIMIT ?
                """, (row, n) -> new TopClass(row.getString("title"), row.getLong("booking_count"),
                        row.getBigDecimal("fill_rate")), from, to, limit);

        var trainers = jdbc.query(BOUNDS + """
                , pt_totals AS (
                    SELECT b.trainer_id, COUNT(*) AS sessions
                    FROM pt_bookings b JOIN trainer_time_slots s ON s.id = b.trainer_time_slot_id CROSS JOIN bounds d
                    WHERE b.status = 'COMPLETED'
                      AND (d.first_day IS NULL OR s.start_time >= d.first_day)
                      AND (d.last_day IS NULL OR s.start_time < d.last_day + 1)
                    GROUP BY b.trainer_id
                ), review_sessions AS (
                    SELECT c.trainer_id, c.start_time AS session_time, r.rating
                    FROM reviews r JOIN class_bookings b ON b.id = r.class_booking_id
                    JOIN gym_classes c ON c.id = b.gym_class_id
                    WHERE NOT r.hidden AND b.status = 'COMPLETED'
                    UNION ALL
                    SELECT b.trainer_id, s.start_time, r.rating
                    FROM reviews r JOIN pt_bookings b ON b.id = r.pt_booking_id
                    JOIN trainer_time_slots s ON s.id = b.trainer_time_slot_id
                    WHERE NOT r.hidden AND b.status = 'COMPLETED'
                ), ratings AS (
                    SELECT trainer_id, ROUND(AVG(rating), 2) AS average_rating
                    FROM review_sessions CROSS JOIN bounds d
                    WHERE (d.first_day IS NULL OR session_time >= d.first_day)
                      AND (d.last_day IS NULL OR session_time < d.last_day + 1)
                    GROUP BY trainer_id
                )
                SELECT u.id, u.full_name, COALESCE(p.sessions, 0) AS sessions,
                       COALESCE(r.average_rating, 0) AS average_rating
                FROM users u LEFT JOIN pt_totals p ON p.trainer_id = u.id LEFT JOIN ratings r ON r.trainer_id = u.id
                WHERE u.role = 'TRAINER' AND (p.trainer_id IS NOT NULL OR r.trainer_id IS NOT NULL)
                ORDER BY sessions DESC, average_rating DESC, u.id
                LIMIT ?
                """, (row, n) -> new TopTrainer(row.getLong("id"), row.getString("full_name"),
                        row.getLong("sessions"), row.getBigDecimal("average_rating")), from, to, limit);
        return new TopPerformers(classes, trainers);
    }

    @Transactional(readOnly = true)
    public Trends trends(Period period, LocalDate from, LocalDate to) {
        validateRange(from, to);
        var points = jdbc.query(BOUNDS + """
                , events AS (
                    SELECT completed_at AS event_time, amount AS revenue, 0 AS attendance
                    FROM transactions WHERE status = 'SUCCESS' AND completed_at IS NOT NULL
                    UNION ALL
                    SELECT c.start_time, 0, 1
                    FROM class_bookings b JOIN gym_classes c ON c.id = b.gym_class_id
                    WHERE b.attendance_status = 'PRESENT'
                    UNION ALL
                    SELECT s.start_time, 0, 1
                    FROM pt_bookings b JOIN trainer_time_slots s ON s.id = b.trainer_time_slot_id
                    WHERE b.attendance_status = 'PRESENT'
                )
                SELECT CAST(date_trunc(?, event_time) AS date) AS bucket,
                       SUM(revenue) AS revenue, SUM(attendance) AS attendance
                FROM events CROSS JOIN bounds d
                WHERE (d.first_day IS NULL OR event_time >= d.first_day)
                  AND (d.last_day IS NULL OR event_time < d.last_day + 1)
                GROUP BY bucket ORDER BY bucket
                """, (row, n) -> new DataPoint(period.label(row.getObject("bucket", LocalDate.class)),
                        row.getBigDecimal("revenue"), row.getLong("attendance")), from, to, period.unit);
        return new Trends(points);
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Start date must be on or before end date");
        }
    }

    public enum Period {
        DAILY("day"), WEEKLY("week"), MONTHLY("month");
        private final String unit;
        Period(String unit) { this.unit = unit; }
        private String label(LocalDate date) {
            return this == MONTHLY ? date.format(DateTimeFormatter.ofPattern("MMM uuuu", Locale.ENGLISH)) : date.toString();
        }
    }

    public record Overview(long totalMembers, long totalTrainers, long totalClassesConducted,
                           BigDecimal totalMockRevenue, double attendanceRate, long activeBookingsCount) {}
    public record TopClass(String classTitle, long bookingCount, BigDecimal fillRate) {}
    public record TopTrainer(long trainerId, String trainerName, long totalPTSessions, BigDecimal avgRating) {}
    public record TopPerformers(List<TopClass> topClasses, List<TopTrainer> topTrainers) {}
    public record DataPoint(String label, BigDecimal revenue, long attendanceCount) {}
    public record Trends(List<DataPoint> dataPoints) {}
}
