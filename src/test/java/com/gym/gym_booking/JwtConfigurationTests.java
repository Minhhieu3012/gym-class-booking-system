package com.gym.gym_booking;

import com.gym.gym_booking.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class JwtConfigurationTests {

    @Test
    void rejectsEmptySigningKeyDuringStartup() {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtService.class)
                .withPropertyValues("jwt.secret=", "jwt.access-expiration=60000")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseInstanceOf(IllegalArgumentException.class));
    }
}
