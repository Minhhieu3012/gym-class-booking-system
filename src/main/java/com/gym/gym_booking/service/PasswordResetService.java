package com.gym.gym_booking.service;

import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.UserRepository;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordResetService {
    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final Duration LIFETIME = Duration.ofMinutes(20);
    private final SecureRandom random = new SecureRandom();
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transactions;
    private final ObjectProvider<JavaMailSender> mail;
    private final String from;
    private final URI resetPage;

    public PasswordResetService(JdbcTemplate jdbc, UserRepository users, PasswordEncoder encoder,
            TransactionTemplate transactions, ObjectProvider<JavaMailSender> mail,
            @Value("${gym.password-reset.from:}") String from,
            @Value("${gym.password-reset.public-url:http://localhost:5173/reset-password}") URI resetPage) {
        this.jdbc = jdbc;
        this.users = users;
        this.encoder = encoder;
        this.transactions = transactions;
        this.mail = mail;
        this.from = from;
        this.resetPage = resetPage;
        if (resetPage.getHost() == null || resetPage.getFragment() != null || resetPage.getUserInfo() != null
                || !("https".equals(resetPage.getScheme())
                    || ("http".equals(resetPage.getScheme()) && "localhost".equals(resetPage.getHost())))) {
            throw new IllegalArgumentException("Password reset URL must use HTTPS or local HTTP and have no fragment");
        }
    }

    @Async("passwordResetExecutor")
    public void request(String email, String address) {
        try {
            JavaMailSender sender = mail.getIfAvailable();
            if (sender == null || from.isBlank()) {
                return;
            }
            Delivery delivery = transactions.execute(status -> issue(email, address));
            if (delivery != null) {
                var message = new SimpleMailMessage();
                message.setFrom(from);
                message.setTo(delivery.email());
                message.setSubject("GYM HUB – Đặt lại mật khẩu");
                message.setText("Mở đường dẫn sau trong vòng 20 phút để đặt lại mật khẩu:\n"
                        + resetPage + "#token=" + delivery.token()
                        + "\n\nNếu bạn không gửi yêu cầu này, hãy bỏ qua email.");
                sender.send(message);
            }
        } catch (Exception error) {
            log.warn("Password reset request could not be processed ({})", error.getClass().getSimpleName());
        }
    }

    private Delivery issue(String email, String address) {
        Instant now = Instant.now();
        String emailKey = digest("email:" + email.toLowerCase(Locale.ROOT));
        if (!reserve(digest("address:" + address), now, Duration.ofSeconds(3))
                || !reserve(emailKey, now, Duration.ofMinutes(1))) {
            return null;
        }
        User user = users.findByEmail(email).orElseGet(() -> {
            var matches = users.findAllByEmailIgnoreCase(email);
            return matches.size() == 1 ? matches.get(0) : null;
        });
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            return null;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("""
                UPDATE password_reset_requests SET token_hash = ?, user_id = ?, expires_at = ?
                WHERE request_key = ?
                """, digest(token), user.getId(), Timestamp.from(now.plus(LIFETIME)), emailKey);
        return new Delivery(user.getEmail(), token);
    }

    private boolean reserve(String key, Instant now, Duration wait) {
        return jdbc.update("""
                INSERT INTO password_reset_requests (request_key, requested_at) VALUES (?, ?)
                ON CONFLICT (request_key) DO UPDATE SET requested_at = EXCLUDED.requested_at
                WHERE password_reset_requests.requested_at <= ?
                """, key, Timestamp.from(now), Timestamp.from(now.minus(wait))) == 1;
    }

    @Transactional
    public void reset(String token, String newPassword) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
        }
        var owners = jdbc.queryForList("""
                UPDATE password_reset_requests SET token_hash = NULL, expires_at = NULL
                WHERE token_hash = ? AND expires_at > CURRENT_TIMESTAMP
                RETURNING user_id
                """, Long.class, digest(token));
        if (owners.isEmpty()) {
            throw invalidToken();
        }

        User user = users.findByIdForPasswordReset(owners.get(0))
                .filter(account -> account.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(this::invalidToken);
        user.setPassword(encoder.encode(newPassword));
        user.setPasswordResetVersion(UUID.randomUUID().toString());
    }

    @Scheduled(fixedDelay = 3600000)
    public void purgeExpiredRequests() {
        jdbc.update("DELETE FROM password_reset_requests WHERE requested_at < CURRENT_TIMESTAMP - INTERVAL '1 day'");
    }

    private ResponseStatusException invalidToken() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password reset link is invalid or expired");
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private record Delivery(String email, String token) {}
}
