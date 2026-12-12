package com.gym.gym_booking.controller;

import com.gym.gym_booking.service.AnalyticsReportService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/admin/analytics")
@PreAuthorize("hasRole('ADMIN')")
public class AdminAnalyticsController {

    private final AnalyticsReportService reports;

    public AdminAnalyticsController(AnalyticsReportService reports) {
        this.reports = reports;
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
    public AnalyticsReportService.Overview getAnalyticsOverview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.overview(from, to);
    }
}
