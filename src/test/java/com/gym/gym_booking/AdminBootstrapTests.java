package com.gym.gym_booking;

import com.gym.gym_booking.config.AdminDataInitializer;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminBootstrapTests {

    private static final String BOOTSTRAP_EMAIL = "bootstrap-fixture@example.test";
    private static final String BOOTSTRAP_PASSWORD = "QA-Only!BootstrapPassword2026";

    private final List<User> created = new ArrayList<>();
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(UserRepository.class, () -> users)
            .withBean(PasswordEncoder.class, () -> passwordEncoder)
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withUserConfiguration(AdminDataInitializer.class)
            .withPropertyValues("gym.admin.bootstrap-email=", "gym.admin.bootstrap-password=");

    @Test
    void startupWithoutBootstrapConfigurationCreatesNoAdmin() {
        recordSavedUsers();

        contextRunner.run(context -> context.getBean(AdminDataInitializer.class).run());

        assertThat(created).isEmpty();
    }

    @Test
    void startupCanProvisionExplicitlyConfiguredFirstAdmin() {
        recordSavedUsers();

        configuredRunner().run(context -> context.getBean(AdminDataInitializer.class).run());

        assertThat(created).singleElement().satisfies(admin -> {
            assertThat(admin.getEmail()).isEqualTo(BOOTSTRAP_EMAIL);
            assertThat(admin.getRole()).isEqualTo(UserRole.ADMIN);
            assertThat(admin.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(admin.getPassword()).isNotEqualTo(BOOTSTRAP_PASSWORD);
            assertThat(passwordEncoder.matches(BOOTSTRAP_PASSWORD, admin.getPassword())).isTrue();
        });
    }


    @Test
    void startupDoesNotProvisionAnotherAdminWhenOneExists() {
        recordSavedUsers();
        when(users.existsByRole(UserRole.ADMIN)).thenReturn(true);

        configuredRunner().run(context -> context.getBean(AdminDataInitializer.class).run());

        assertThat(created).isEmpty();
    }

    private ApplicationContextRunner configuredRunner() {
        return contextRunner.withPropertyValues(
                "gym.admin.bootstrap-email=" + BOOTSTRAP_EMAIL,
                "gym.admin.bootstrap-password=" + BOOTSTRAP_PASSWORD);
    }

    private void recordSavedUsers() {
        when(users.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            created.add(user);
            return user;
        });
    }
}
