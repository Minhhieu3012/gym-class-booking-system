package com.gym.gym_booking.service;

import com.gym.gym_booking.dto.feedback.FeedbackResponseDTO;
import com.gym.gym_booking.dto.feedback.FeedbackStatusUpdateRequestDTO;
import com.gym.gym_booking.dto.feedback.FeedbackSubmitRequestDTO;
import com.gym.gym_booking.entity.Feedback;
import com.gym.gym_booking.repository.FeedbackRepository;
import com.gym.gym_booking.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
public class FeedbackService {

    private final FeedbackRepository feedbacks;
    private final UserRepository users;

    public FeedbackService(FeedbackRepository feedbacks, UserRepository users) {
        this.feedbacks = feedbacks;
        this.users = users;
    }

    @Transactional
    public FeedbackResponseDTO submit(FeedbackSubmitRequestDTO request, String memberEmail) {
        var member = users.findByEmail(memberEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
        Feedback feedback = new Feedback();
        feedback.setMember(member);
        feedback.setCategory(request.category().strip());
        feedback.setSubject(request.subject().strip());
        feedback.setDescription(request.description().strip());
        feedback.setAttachmentUrl(validateAttachment(request.attachmentUrl()));
        feedback.setStatus(Feedback.Status.OPEN);
        LocalDateTime now = LocalDateTime.now();
        feedback.setCreatedAt(now);
        feedback.setUpdatedAt(now);
        return toResponse(feedbacks.save(feedback));
    }

    @Transactional(readOnly = true)
    public Page<FeedbackResponseDTO> list(String category, Feedback.Status status, Pageable pageable) {
        String filter = category == null || category.isBlank() ? null : category.strip().toLowerCase(Locale.ROOT);
        return feedbacks.findFiltered(filter, status, pageable).map(this::toResponse);
    }

    @Transactional
    public FeedbackResponseDTO updateStatus(Long id, FeedbackStatusUpdateRequestDTO request) {
        Feedback feedback = feedbacks.findForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Feedback not found"));
        feedback.setStatus(request.status());
        if (request.adminNote() != null) {
            feedback.setAdminNote(request.adminNote().isBlank() ? null : request.adminNote().strip());
        }
        feedback.setUpdatedAt(LocalDateTime.now());
        return toResponse(feedback);
    }

    private String validateAttachment(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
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

    private FeedbackResponseDTO toResponse(Feedback feedback) {
        return new FeedbackResponseDTO(
                feedback.getId(),
                feedback.getMember().getId(),
                feedback.getCategory(),
                feedback.getSubject(),
                feedback.getDescription(),
                feedback.getAttachmentUrl(),
                feedback.getStatus(),
                feedback.getAdminNote(),
                feedback.getCreatedAt(),
                feedback.getUpdatedAt()
        );
    }
}
