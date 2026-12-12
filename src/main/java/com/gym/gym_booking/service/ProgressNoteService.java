package com.gym.gym_booking.service;

import com.gym.gym_booking.dto.progress_note.CreateProgressNoteRequestDTO;
import com.gym.gym_booking.dto.progress_note.ProgressNoteMemberDTO;
import com.gym.gym_booking.dto.progress_note.ProgressNoteResponseDTO;
import com.gym.gym_booking.entity.ProgressNote;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.NotificationType;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.repository.ProgressNoteRepository;
import com.gym.gym_booking.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class ProgressNoteService {

    private final ProgressNoteRepository notes;
    private final UserRepository users;
    private final NotificationService notifications;

    public ProgressNoteService(ProgressNoteRepository notes, UserRepository users, NotificationService notifications) {
        this.notes = notes;
        this.users = users;
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public List<ProgressNoteMemberDTO> getTrainingMembers(String principal) {
        User trainer = currentUser(principal);
        return users.findTrainingMembers(trainer.getId(), null).stream()
                .map(member -> new ProgressNoteMemberDTO(member.getId(), member.getFullName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<ProgressNoteResponseDTO> getTrainerNotes(String principal, Pageable pageable) {
        User trainer = currentUser(principal);
        return notes.findByTrainerId(trainer.getId(), pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<ProgressNoteResponseDTO> getMemberNotes(String principal, Long memberId, Pageable pageable) {
        User actor = currentUser(principal);
        switch (actor.getRole()) {
            case MEMBER -> {
                if (!actor.getId().equals(memberId)) {
                    throw new AccessDeniedException("You can only view your own progress notes");
                }
            }
            case TRAINER -> requireTrainingMember(actor.getId(), memberId);
            case ADMIN -> users.findById(memberId).filter(user -> user.getRole() == UserRole.MEMBER)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Member not found"));
        }

        return notes.findByMemberId(memberId, pageable).map(this::toResponse);
    }

    @Transactional
    public ProgressNoteResponseDTO create(String principal, CreateProgressNoteRequestDTO request) {
        User trainer = currentUser(principal);
        User member = requireTrainingMember(trainer.getId(), request.getMemberId());

        ProgressNote note = new ProgressNote();
        note.setMember(member);
        note.setTrainer(trainer);
        note.setContent(request.getContent().strip());
        ProgressNote saved = notes.saveAndFlush(note);
        notifications.createNotification(member, "Huấn luyện viên đã thêm một ghi chú tiến độ mới.",
                NotificationType.TRAINER_NOTE);
        ProgressNoteResponseDTO response = toResponse(saved);
        response.setMessage("Lưu ghi chú tiến độ thành công");
        return response;
    }

    @Transactional
    public ProgressNoteResponseDTO update(String principal, Long id, String content) {
        User trainer = currentUser(principal);
        ProgressNote note = findNoteForUpdate(id);
        requireOwner(trainer, note);
        note.setContent(content.strip());
        return toResponse(notes.saveAndFlush(note));
    }

    @Transactional
    public void delete(String principal, Long id) {
        User actor = currentUser(principal);
        ProgressNote note = findNoteForUpdate(id);
        if (actor.getRole() != UserRole.ADMIN) {
            requireOwner(actor, note);
        }
        notes.delete(note);
    }

    private User requireTrainingMember(Long trainerId, Long memberId) {
        return users.findTrainingMembers(trainerId, memberId).stream().findFirst()
                .orElseThrow(() -> new AccessDeniedException("You can only access members you train"));
    }

    private User currentUser(String principal) {
        return users.findByEmail(principal)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User is not authenticated"));
    }

    private ProgressNote findNoteForUpdate(Long id) {
        return notes.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Progress note not found"));
    }

    private void requireOwner(User trainer, ProgressNote note) {
        if (!trainer.getId().equals(note.getTrainer().getId())) {
            throw new AccessDeniedException("You can only change progress notes you created");
        }
    }

    private ProgressNoteResponseDTO toResponse(ProgressNote note) {
        return ProgressNoteResponseDTO.builder()
                .id(note.getId())
                .memberId(note.getMember().getId())
                .memberName(note.getMember().getFullName())
                .trainerId(note.getTrainer().getId())
                .content(note.getContent())
                .createdAt(note.getCreatedAt())
                .updatedAt(note.getUpdatedAt())
                .build();
    }
}
