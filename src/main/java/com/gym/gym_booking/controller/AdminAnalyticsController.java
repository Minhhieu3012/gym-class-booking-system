package com.gym.gym_booking.controller;

import com.gym.gym_booking.entity.GymClass;
import com.gym.gym_booking.enums.AttendanceStatus;
import com.gym.gym_booking.service.AnalyticsReportService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.RequestParam;
import java.time.LocalDate;
import com.gym.gym_booking.entity.Transaction;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.GymClassStatus;
import com.gym.gym_booking.enums.TransactionStatus;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.repository.ClassBookingRepository;
import com.gym.gym_booking.repository.GymClassRepository;
import com.gym.gym_booking.repository.PTBookingRepository;
import com.gym.gym_booking.repository.TransactionRepository;
import com.gym.gym_booking.repository.UserRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@RestController
@RequestMapping("/admin/analytics")
@PreAuthorize("hasRole('ADMIN')")
public class AdminAnalyticsController {

    private final UserRepository userRepository;
    private final AnalyticsReportService reports;
    private final GymClassRepository gymClassRepository;
    private final TransactionRepository transactionRepository;
    private final ClassBookingRepository classBookingRepository;
    private final PTBookingRepository ptBookingRepository;

    public AdminAnalyticsController(
            UserRepository userRepository,
            GymClassRepository gymClassRepository,
            TransactionRepository transactionRepository,
            ClassBookingRepository classBookingRepository,
            PTBookingRepository ptBookingRepository,
            AnalyticsReportService reports
    ) {
        this.userRepository = userRepository;
        this.reports = reports;
        this.gymClassRepository = gymClassRepository;
        this.transactionRepository = transactionRepository;
        this.classBookingRepository = classBookingRepository;
        this.ptBookingRepository = ptBookingRepository;
    }

    @GetMapping("/top-performers")
    public AnalyticsReportService.TopPerformers getTopPerformers(@RequestParam(defaultValue = "5") int limit,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.topPerformers(limit, from, to);
    }

    @GetMapping("/trends")
    public AnalyticsReportService.Trends getTrends(
            @RequestParam(defaultValue = "MONTHLY") AnalyticsReportService.Period period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.trends(period, from, to);
    }

    @GetMapping("/overview")
    public ResponseEntity<Map<String, Object>> getAnalyticsOverview() {
        List<User> users = userRepository.findAll();
        long totalMembers = users.stream().filter(u -> u.getRole() == UserRole.MEMBER).count();
        long totalTrainers = users.stream().filter(u -> u.getRole() == UserRole.TRAINER).count();

        List<GymClass> classes = gymClassRepository.findAll();
        long totalClassesConducted = classes.stream().filter(c -> 
            c.getStatus() == GymClassStatus.COMPLETED || 
            (c.getEndTime() != null && c.getEndTime().isBefore(LocalDateTime.now()))
        ).count();
        if (totalClassesConducted == 0 && !classes.isEmpty()) {
            totalClassesConducted = classes.size();
        }

        List<Transaction> transactions = transactionRepository.findAll();
        BigDecimal totalRevenue = transactions.stream()
                .filter(t -> t.getStatus() == TransactionStatus.SUCCESS && t.getAmount() != null)
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        var classBookings = classBookingRepository.findAll();
        var ptBookings = ptBookingRepository.findAll();
        long activeClassBookings = classBookings.stream()
                .filter(b -> b.getStatus() != null && b.getStatus().name().equalsIgnoreCase("CONFIRMED"))
                .count();
        long activePTBookings = ptBookings.stream()
                .filter(b -> b.getStatus() != null && b.getStatus().name().equalsIgnoreCase("CONFIRMED"))
                .count();

        Map<Boolean, Long> attendance = Stream.concat(
                        classBookings.stream().map(booking -> booking.getAttendanceStatus()),
                        ptBookings.stream().map(booking -> booking.getAttendanceStatus()))
                .filter(status -> status == AttendanceStatus.PRESENT || status == AttendanceStatus.ABSENT)
                .collect(Collectors.partitioningBy(status -> status == AttendanceStatus.PRESENT, Collectors.counting()));
        long present = attendance.get(true);
        long marked = present + attendance.get(false);
        double attendanceRate = marked == 0 ? 0.0 : 100.0 * present / marked;

        Map<String, Object> response = new HashMap<>();
        response.put("totalMembers", totalMembers);
        response.put("totalTrainers", totalTrainers);
        response.put("totalClassesConducted", totalClassesConducted);
        response.put("totalMockRevenue", totalRevenue);
        response.put("attendanceRate", attendanceRate);
        response.put("activeBookingsCount", activeClassBookings + activePTBookings);

        return ResponseEntity.ok(response);
    }
}
