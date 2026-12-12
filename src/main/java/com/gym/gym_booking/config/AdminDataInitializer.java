package com.gym.gym_booking.config;

import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Component
@Order(1)
public class AdminDataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;
    private final String bootstrapEmail;
    private final String bootstrapPassword;

    public AdminDataInitializer(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbc,
            @Value("${gym.admin.bootstrap-email:}") String bootstrapEmail,
            @Value("${gym.admin.bootstrap-password:}") String bootstrapPassword
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
        this.bootstrapEmail = bootstrapEmail.trim();
        this.bootstrapPassword = bootstrapPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (bootstrapEmail.isEmpty() && !StringUtils.hasText(bootstrapPassword)) {
            return;
        }

        if (bootstrapEmail.isEmpty() || !StringUtils.hasText(bootstrapPassword)) {
            throw new IllegalStateException("Set both the admin bootstrap email and password");
        }

        // Serialize first-admin provisioning across instances before checking the users table.
        jdbc.execute("LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE");
        if (userRepository.existsByRole(UserRole.ADMIN)) {
            return;
        }

        if (userRepository.existsByEmail(bootstrapEmail)) {
            throw new IllegalStateException("The admin bootstrap email belongs to an existing account");
        }

        User admin = new User();
        admin.setEmail(bootstrapEmail);
        admin.setPassword(passwordEncoder.encode(bootstrapPassword));
        admin.setFullName("System Administrator");
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        userRepository.save(admin);
    }
}
