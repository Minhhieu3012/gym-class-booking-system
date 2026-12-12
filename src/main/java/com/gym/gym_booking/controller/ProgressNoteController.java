package com.gym.gym_booking.controller;

import com.gym.gym_booking.dto.progress_note.CreateProgressNoteRequestDTO;
import com.gym.gym_booking.dto.progress_note.ProgressNoteMemberDTO;
import com.gym.gym_booking.dto.progress_note.ProgressNoteResponseDTO;
import com.gym.gym_booking.dto.progress_note.UpdateProgressNoteRequestDTO;
import com.gym.gym_booking.service.ProgressNoteService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class ProgressNoteController {

    private final ProgressNoteService notes;

    public ProgressNoteController(ProgressNoteService notes) {
        this.notes = notes;
    }

    @GetMapping("/progress-notes/members")
    @PreAuthorize("hasRole('TRAINER')")
    public List<ProgressNoteMemberDTO> getTrainingMembers(Authentication authentication) {
        return notes.getTrainingMembers(authentication.getName());
    }

    @GetMapping("/progress-notes")
    @PreAuthorize("hasRole('TRAINER')")
    public Page<ProgressNoteResponseDTO> getTrainerNotes(Authentication authentication,
            @PageableDefault(size = 10, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable) {
        return notes.getTrainerNotes(authentication.getName(), pageable);
    }

    @GetMapping("/members/{memberId}/progress-notes")
    @PreAuthorize("hasAnyRole('MEMBER', 'TRAINER', 'ADMIN')")
    public Page<ProgressNoteResponseDTO> getMemberNotes(Authentication authentication, @PathVariable Long memberId,
            @PageableDefault(size = 10, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable) {
        return notes.getMemberNotes(authentication.getName(), memberId, pageable);
    }

    @PostMapping("/progress-notes")
    @PreAuthorize("hasRole('TRAINER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ProgressNoteResponseDTO create(Authentication authentication,
            @Valid @RequestBody CreateProgressNoteRequestDTO request) {
        return notes.create(authentication.getName(), request);
    }

    @PatchMapping("/progress-notes/{id}")
    @PreAuthorize("hasRole('TRAINER')")
    public ProgressNoteResponseDTO update(Authentication authentication, @PathVariable Long id,
            @Valid @RequestBody UpdateProgressNoteRequestDTO request) {
        return notes.update(authentication.getName(), id, request.content());
    }

    @DeleteMapping("/progress-notes/{id}")
    @PreAuthorize("hasAnyRole('TRAINER', 'ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable Long id) {
        notes.delete(authentication.getName(), id);
    }
}
