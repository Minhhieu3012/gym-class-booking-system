package com.gym.gym_booking.config;

import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import com.gym.gym_booking.security.JWTAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JWTAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(
            JWTAuthenticationFilter jwtAuthenticationFilter
    ) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http
    ) throws Exception {

        http
                // 1. Kích hoạt CORS trong Spring Security
                .cors(Customizer.withDefaults()) 
                
                .csrf(csrf -> csrf.disable())

                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"Phiên đăng nhập đã hết hạn hoặc không hợp lệ. Vui lòng đăng nhập lại.\"}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"code\":\"FORBIDDEN\",\"message\":\"Bạn không có quyền thực hiện thao tác này.\"}");
                        })
                )

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        .requestMatchers(HttpMethod.POST, "/auth/register-admin").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/reviews").hasRole("MEMBER")
                        .requestMatchers(HttpMethod.PATCH, "/reviews/**").hasRole("ADMIN")
                        .requestMatchers("/progress-notes", "/progress-notes/**").authenticated()
                        .requestMatchers(
                                "/auth/login",
                                "/auth/register",
                                "/auth/register-trainer",
                                "/auth/forgot-password",
                                "/auth/reset-password"
                        ).permitAll()

                        .requestMatchers(
                                "/upload",
                                "/uploads/**",
                                "/packages",
                                "/packages/**",
                                "/trainers",
                                "/trainers/**",
                                "/rooms",
                                "/rooms/**",
                                "/class-types",
                                "/class-types/**",
                                "/classes",
                                "/classes/**",
                                "/class-bookings",
                                "/class-bookings/**",
                                "/pt-bookings",
                                "/pt-bookings/**",
                                "/reviews",
                                "/reviews/**",
                                "/notifications",
                                "/notifications/**",
                                "/ws",
                                "/ws/**"
                        ).permitAll()

                        .requestMatchers("/chat/**").authenticated()

                        .anyRequest().authenticated()
                )

                .addFilterBefore(
                        jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration configuration
    ) throws Exception {

        return configuration.getAuthenticationManager();
    }

    // 2. Cấu hình chi tiết bộ lọc CORS để cho phép Frontend gọi API
    @Bean
    public CorsFilter corsFilter() {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        CorsConfiguration config = new CorsConfiguration();
        
        // Cho phép gửi kèm thông tin xác thực (token)
        config.setAllowCredentials(true); 
        
        // Cho phép các cổng Vite của bạn truy cập
        config.setAllowedOrigins(Arrays.asList("http://localhost:5173", "http://localhost:5174")); 
        
        // Cho phép tất cả các header và method (GET, POST, PATCH,...)
        config.setAllowedHeaders(Arrays.asList("*"));
        config.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }
}
