package com.gym.gym_booking;

import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.UserRepository;
import com.gym.gym_booking.security.CustomUserDetailsService;
import com.gym.gym_booking.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AdminRegistrationAccessTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private CustomUserDetailsService details;

    @Test
    void guestMustAuthenticateBeforeAdminRegistration() throws Exception {
        mvc.perform(post("/auth/register-admin")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MEMBER", "TRAINER"})
    void authenticatedNonAdminCannotAccessAdminRegistration(String role) throws Exception {
        mvc.perform(post("/auth/register-admin").with(user("qa-user").roles(role)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void existingAdminCanReachRegistrationValidation() throws Exception {
        mvc.perform(post("/auth/register-admin")
                        .with(user("qa-admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }


    @Test
    @Transactional
    void aLockedAdminCannotReuseAnAccessToken() throws Exception {
        User admin = new User();
        admin.setEmail("qa-jwt-" + UUID.randomUUID() + "@example.test");
        admin.setFullName("QA Admin");
        admin.setPassword("unused-by-token-test");
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        users.saveAndFlush(admin);
        String bearer = "Bearer " + jwtService.generateAccessToken(details.loadUserByUsername(admin.getEmail()));

        mvc.perform(post("/auth/register-admin").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isBadRequest());

        admin.setStatus(UserStatus.LOCKED);
        users.saveAndFlush(admin);

        mvc.perform(post("/auth/register-admin").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/auth/register", "/auth/register-trainer", "/auth/login"})
    void guestCanStillReachPublicAuthenticationEndpoints(String path) throws Exception {
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
