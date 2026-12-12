package com.gym.gym_booking.controller;

import com.gym.gym_booking.service.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class PasswordResetController {
    private final PasswordResetService passwordReset;

    public PasswordResetController(PasswordResetService passwordReset) {
        this.passwordReset = passwordReset;
    }

    @PostMapping("/forgot-password")
    public Map<String, String> requestReset(@Valid @RequestBody ForgotRequest request, HttpServletRequest http) {
        passwordReset.request(request.email(), http.getRemoteAddr());
        return Map.of("message", "If the email is registered, password reset instructions will be sent.");
    }

    @PostMapping("/reset-password")
    public Map<String, String> reset(@Valid @RequestBody ResetRequest request) {
        passwordReset.reset(request.token(), request.newPassword());
        return Map.of("message", "Password reset successfully. You can now sign in.");
    }

    public record ForgotRequest(@NotBlank @Email @Size(max = 255) String email) {}

    public record ResetRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&]).+$") String newPassword) {}
}
