package com.gym.gym_booking.controller;

import com.gym.gym_booking.dto.review.CreateReviewRequestDTO;
import com.gym.gym_booking.dto.review.ReviewResponseDTO;
import com.gym.gym_booking.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/reviews")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping
    public ResponseEntity<Page<ReviewResponseDTO>> getAllReviews(
            @RequestParam(required = false) Integer rating,
            @RequestParam(required = false) Boolean hidden,
            Authentication authentication,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(reviewService.getAllReviews(rating, hidden, authentication, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReviewResponseDTO> getReviewById(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(reviewService.getReviewById(id, authentication));
    }

    @PatchMapping("/{id}/hide")
    public ResponseEntity<ReviewResponseDTO> hideReview(@PathVariable Long id) {
        return ResponseEntity.ok(reviewService.setHidden(id, true));
    }

    @PatchMapping("/{id}/show")
    public ResponseEntity<ReviewResponseDTO> showReview(@PathVariable Long id) {
        return ResponseEntity.ok(reviewService.setHidden(id, false));
    }

    @PostMapping
    public ResponseEntity<ReviewResponseDTO> createReview(
            @Valid @RequestBody CreateReviewRequestDTO request,
            Authentication authentication
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reviewService.createReview(request, authentication));
    }
}
