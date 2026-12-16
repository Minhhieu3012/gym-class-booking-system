package com.gym.gym_booking.controller;

import com.gym.gym_booking.dto.feedback.FeedbackResponseDTO;
import com.gym.gym_booking.dto.feedback.FeedbackStatusUpdateRequestDTO;
import com.gym.gym_booking.dto.feedback.FeedbackSubmitRequestDTO;
import com.gym.gym_booking.entity.Feedback;
import com.gym.gym_booking.service.FeedbackService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/feedbacks")
public class FeedbackController {

    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    @PostMapping
    @PreAuthorize("hasRole('MEMBER')")
    @ResponseStatus(HttpStatus.CREATED)
    public FeedbackResponseDTO submit(
            @Valid @RequestBody FeedbackSubmitRequestDTO request,
            Authentication authentication
    ) {
        return feedbackService.submit(request, authentication.getName());
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public Page<FeedbackResponseDTO> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Feedback.Status status,
            @PageableDefault(size = 10, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return feedbackService.list(category, status, pageable);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public FeedbackResponseDTO update(
            @PathVariable Long id,
            @Valid @RequestBody FeedbackStatusUpdateRequestDTO request
    ) {
        return feedbackService.updateStatus(id, request);
    }
}
