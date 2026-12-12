package com.gym.gym_booking;

import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.UserRepository;
import com.gym.gym_booking.security.CustomUserDetailsService;
import com.gym.gym_booking.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "gym.password-reset.from=qa@example.test")
@AutoConfigureMockMvc
class UserFlowsTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired JwtService jwt;
    @Autowired CustomUserDetailsService details;
    @MockitoBean JavaMailSender mail;
    private User fixture;
    private final String address = UUID.randomUUID().toString();

    @AfterEach void cleanFixture() {
        if (fixture == null) return;
        jdbc.update("DELETE FROM password_reset_requests WHERE user_id = ?", fixture.getId());
        users.deleteById(fixture.getId());
    }

    @Test void forgotPasswordRespondsGenericallyToUnknownAddress() throws Exception {
        String response = ask("qa-missing@example.test");
        assertThat(response).contains("If the email is registered");
        verifyNoInteractions(mail);
    }

    @Test void administratorCanGetScheduleConflicts() throws Exception {
        mvc.perform(get("/admin/classes/conflicts").with(user("qa").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.conflicts").isArray());
        mvc.perform(get("/admin/classes/conflicts").with(user("qa").roles("MEMBER")))
                .andExpect(status().isForbidden());
    }

    @Test void emailedTokenResetsPasswordOnceAndRevokesEarlierJwt() throws Exception {
        createMember();
        String oldJwt = jwt.generateAccessToken(details.loadUserByUsername(fixture.getEmail()));
        String token = emailToken();
        ask(fixture.getEmail(), "alternate-" + address);
        verify(mail, after(400).times(1)).send(any(SimpleMailMessage.class));
        assertThat(jdbc.queryForObject("SELECT token_hash FROM password_reset_requests WHERE user_id = ?",
                String.class, fixture.getId())).hasSize(64).isNotEqualTo(token);
        mvc.perform(reset(token)).andExpect(status().isOk());
        mvc.perform(reset(token)).andExpect(status().isBadRequest());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + oldJwt))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + fixture.getEmail() + "\",\"password\":\"Updated!Password2026\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test void expiredTokenCannotChangePassword() throws Exception {
        createMember();
        String token = emailToken();
        jdbc.update("UPDATE password_reset_requests SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE user_id = ?",
                fixture.getId());
        mvc.perform(reset(token)).andExpect(status().isBadRequest());
        assertThat(encoder.matches("Original!Password2026", users.findById(fixture.getId()).orElseThrow().getPassword())).isTrue();
    }

    private void createMember() {
        var member = new User();
        member.setFullName("Reset QA");
        member.setEmail(UUID.randomUUID() + "@example.test");
        member.setRole(UserRole.MEMBER);
        member.setStatus(UserStatus.ACTIVE);
        member.setPassword(encoder.encode("Original!Password2026"));
        fixture = users.save(member);
    }

    private String ask(String email) throws Exception {
        return ask(email, address);
    }

    private String ask(String email, String origin) throws Exception {
        return mvc.perform(post("/auth/forgot-password")
                        .with(request -> { request.setRemoteAddr(origin); return request; })
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String emailToken() throws Exception {
        assertThat(ask(fixture.getEmail())).contains("If the email is registered");
        var sent = forClass(SimpleMailMessage.class);
        verify(mail, timeout(5000)).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly(fixture.getEmail());
        var match = Pattern.compile("#token=([A-Za-z0-9_-]{43})").matcher(sent.getValue().getText());
        assertThat(match.find()).isTrue();
        return match.group(1);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder reset(String token) {
        return post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"Updated!Password2026\"}");
    }
}
