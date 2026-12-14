package com.gym.gym_booking.controller;

import com.gym.gym_booking.dto.review.CreateReviewRequestDTO;
import com.gym.gym_booking.dto.review.ReviewResponseDTO;
import com.gym.gym_booking.entity.ClassBooking;
import com.gym.gym_booking.entity.PTBooking;
import com.gym.gym_booking.entity.Review;
import com.gym.gym_booking.enums.ClassBookingStatus;
import com.gym.gym_booking.enums.PTBookingStatus;
import com.gym.gym_booking.repository.ClassBookingRepository;
import com.gym.gym_booking.repository.PTBookingRepository;
import com.gym.gym_booking.repository.ReviewRepository;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/reviews")
public class ReviewController {

    private final ReviewRepository reviewRepository;
    private final ClassBookingRepository classBookingRepository;
    private final PTBookingRepository ptBookingRepository;

    public ReviewController(
            ReviewRepository reviewRepository,
            ClassBookingRepository classBookingRepository,
            PTBookingRepository ptBookingRepository
    ) {
        this.reviewRepository = reviewRepository;
        this.classBookingRepository = classBookingRepository;
        this.ptBookingRepository = ptBookingRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<Page<ReviewResponseDTO>> getAllReviews(
            @RequestParam(required = false) Integer rating,
            @RequestParam(required = false) Boolean hidden,
            Authentication authentication,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        boolean admin = isAdmin(authentication);
        Page<Review> page = reviewRepository.findAllFiltered(rating, admin ? hidden : Boolean.FALSE, pageable);
        return ResponseEntity.ok(page.map(review -> toResponse(review, admin)));
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<ReviewResponseDTO> getReviewById(
            @PathVariable Long id,
            Authentication authentication
    ) {
        boolean admin = isAdmin(authentication);
        Review review = reviewRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Review not found"));
        if (Boolean.TRUE.equals(review.getHidden()) && !admin) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Review not found");
        }
        return ResponseEntity.ok(toResponse(review, admin));
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
    }

    @PatchMapping("/{id}/hide")
    @Transactional
    public ResponseEntity<ReviewResponseDTO> hideReview(@PathVariable Long id) {
        Review review = reviewRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Review not found with id: " + id));
        review.setHidden(true);
        Review saved = reviewRepository.save(review);
        return ResponseEntity.ok(toResponse(saved, true));
    }

    @PatchMapping("/{id}/show")
    @Transactional
    public ResponseEntity<ReviewResponseDTO> showReview(@PathVariable Long id) {
        Review review = reviewRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Review not found with id: " + id));
        review.setHidden(false);
        Review saved = reviewRepository.save(review);
        return ResponseEntity.ok(toResponse(saved, true));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ReviewResponseDTO> createReview(
            @Valid @RequestBody CreateReviewRequestDTO request, Authentication authentication) {
        Long classBookingId = request.getClassBookingId();
        Long ptBookingId = request.getPtBookingId();
        if ((classBookingId == null) == (ptBookingId == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select exactly one booking to review");
        }

        Review review = new Review();
        review.setRating(request.getRating());
        review.setComment(request.getComment());
        review.setHidden(false);
        if (classBookingId != null) {
            ClassBooking booking = classBookingRepository.findByIdForUpdate(classBookingId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Class booking not found"));
            validateReview(booking.getMember().getEmail(), authentication,
                    booking.getStatus() == ClassBookingStatus.COMPLETED);
            if (reviewRepository.existsByClassBookingId(classBookingId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking has already been reviewed");
            }
            review.setClassBooking(booking);
            review.setMember(booking.getMember());
        } else {
            PTBooking booking = ptBookingRepository.findByIdForUpdate(ptBookingId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "PT booking not found"));
            validateReview(booking.getMember().getEmail(), authentication,
                    booking.getStatus() == PTBookingStatus.COMPLETED);
            if (reviewRepository.existsByPtBookingId(ptBookingId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking has already been reviewed");
            }
            review.setPtBooking(booking);
            review.setMember(booking.getMember());
        }

        ReviewResponseDTO response = toResponse(reviewRepository.save(review), true);
        response.setMessage("Đánh giá thành công");
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    private void validateReview(String memberEmail, Authentication authentication, boolean completed) {
        if (!memberEmail.equals(authentication.getName())) {
            throw new AccessDeniedException("You can only review your own booking");
        }
        if (!completed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only completed bookings can be reviewed");
        }
    }

    private ReviewResponseDTO toResponse(Review review, boolean includeMemberEmail) {
        String memberName = review.getMember() != null ? review.getMember().getFullName() : "Hội viên";
        String targetType = "CLASS";
        String targetName = "--";

        if (review.getClassBooking() != null && review.getClassBooking().getGymClass() != null) {
            targetType = "CLASS";
            targetName = review.getClassBooking().getGymClass().getTitle();
        } else if (review.getPtBooking() != null) {
            targetType = "PT";
            if (review.getPtBooking().getTrainer() != null) {
                targetName = "PT: " + review.getPtBooking().getTrainer().getFullName();
            } else {
                targetName = "PT cá nhân";
            }
        }

        String memberAvatar = review.getMember() != null ? review.getMember().getAvatarUrl() : null;

        ReviewResponseDTO dto = new ReviewResponseDTO();
        dto.setId(review.getId());
        dto.setRating(review.getRating());
        dto.setComment(review.getComment());
        dto.setHidden(review.getHidden());
        dto.setCreatedAt(review.getCreatedAt());
        dto.setClassBookingId(review.getClassBooking() != null ? review.getClassBooking().getId() : null);
        dto.setPtBookingId(review.getPtBooking() != null ? review.getPtBooking().getId() : null);
        dto.setDemo(review.getClassBooking() == null && review.getPtBooking() == null);
        dto.setMemberName(memberName);
        if (includeMemberEmail) {
            dto.setMemberEmail(review.getMember() != null ? review.getMember().getEmail() : "");
        }
        dto.setMemberAvatar(memberAvatar);
        dto.setTargetType(targetType);
        dto.setTargetName(targetName);
        return dto;
    }
}
