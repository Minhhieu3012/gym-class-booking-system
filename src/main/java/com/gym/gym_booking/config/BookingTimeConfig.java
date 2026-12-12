package com.gym.gym_booking.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
public class BookingTimeConfig {

    @Bean
    Clock bookingClock() {
        return Clock.systemDefaultZone();
    }
}
