package com.gym.gym_booking.controller;

import com.gym.gym_booking.entity.Feedback;
import com.gym.gym_booking.repository.FeedbackRepository;
import com.gym.gym_booking.repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/feedbacks")
public class FeedbackController {
    private final FeedbackRepository feedbacks;
    private final UserRepository users;

    public FeedbackController(FeedbackRepository feedbacks, UserRepository users) {
        this.feedbacks = feedbacks;
        this.users = users;
    }

    @PostMapping
    @PreAuthorize("hasRole('MEMBER')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public FeedbackResponse submit(@Valid @RequestBody SubmitRequest request, Authentication authentication) {
        var member = users.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
        Feedback feedback = new Feedback();
        feedback.setMember(member);
        feedback.setCategory(request.category().strip());
        feedback.setSubject(request.subject().strip());
        feedback.setDescription(request.description().strip());
        feedback.setAttachmentUrl(attachment(request.attachmentUrl()));
        feedback.setStatus(Feedback.Status.OPEN);
        LocalDateTime now = LocalDateTime.now();
        feedback.setCreatedAt(now);
        feedback.setUpdatedAt(now);
        return toResponse(feedbacks.save(feedback));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Page<FeedbackResponse> list(@RequestParam(required = false) String category,
            @RequestParam(required = false) Feedback.Status status,
            @PageableDefault(size = 10, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable) {
        String filter = category == null || category.isBlank() ? null : category.strip().toLowerCase(Locale.ROOT);
        return feedbacks.findFiltered(filter, status, pageable).map(this::toResponse);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public FeedbackResponse update(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        Feedback feedback = feedbacks.findForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Feedback not found"));
        feedback.setStatus(request.status());
        if (request.adminNote() != null) {
            feedback.setAdminNote(request.adminNote().isBlank() ? null : request.adminNote().strip());
        }
        feedback.setUpdatedAt(LocalDateTime.now());
        return toResponse(feedback);
    }

    private String attachment(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            URI url = URI.create(value.strip());
            if (url.getHost() != null && url.getUserInfo() == null
                    && ("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))) {
                return url.toString();
            }
        } catch (IllegalArgumentException ignored) {
            // Report malformed and unsupported URLs through the same validation response.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Attachment must be an HTTP or HTTPS URL");
    }

    private FeedbackResponse toResponse(Feedback feedback) {
        return new FeedbackResponse(feedback.getId(), feedback.getMember().getId(), feedback.getCategory(),
                feedback.getSubject(), feedback.getDescription(), feedback.getAttachmentUrl(), feedback.getStatus(),
                feedback.getAdminNote(), feedback.getCreatedAt(), feedback.getUpdatedAt());
    }

    public record SubmitRequest(@NotBlank @Size(max = 100) String category, @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 5000) String description, @Size(max = 2048) String attachmentUrl) {}
    public record StatusRequest(@NotNull Feedback.Status status, @Size(max = 5000) String adminNote) {}
    public record FeedbackResponse(Long id, Long memberId, String category, String subject, String description,
            String attachmentUrl, Feedback.Status status, String adminNote, LocalDateTime createdAt, LocalDateTime updatedAt) {}
}
