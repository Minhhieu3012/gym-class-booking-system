package com.gym.gym_booking;

import com.gym.gym_booking.config.SecurityConfig;
import com.gym.gym_booking.controller.UploadController;
import com.gym.gym_booking.exception.GlobalExceptionHandler;
import com.gym.gym_booking.security.CustomUserDetailsService;
import com.gym.gym_booking.security.JWTAuthenticationFilter;
import com.gym.gym_booking.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {UploadController.class, UploadAndExceptionHandlingTests.JsonEchoTestController.class})
@Import({
        SecurityConfig.class,
        JWTAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        UploadAndExceptionHandlingTests.SecurityTestBeans.class,
        UploadAndExceptionHandlingTests.JsonEchoTestController.class
})
class UploadAndExceptionHandlingTests {

    @TempDir
    static Path tempUploadDir;

    @DynamicPropertySource
    static void registerUploadDir(DynamicPropertyRegistry registry) {
        registry.add("gym.upload.dir", () -> tempUploadDir.toString());
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private GlobalExceptionHandler exceptionHandler;

    private static final byte[] VALID_PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    @TestConfiguration
    static class SecurityTestBeans {
        @Bean
        JwtService jwtService() {
            return new JwtService("integration-test-signing-key-no-production-use", 3_600_000L);
        }

        @Bean
        CustomUserDetailsService customUserDetailsService() {
            return new CustomUserDetailsService(null) {
                @Override
                public UserDetails loadUserByUsername(String username) {
                    throw new UsernameNotFoundException(username);
                }
            };
        }
    }

    @RestController
    static class JsonEchoTestController {
        @PostMapping("/test-json-echo")
        Map<String, Object> echo(@RequestBody Map<String, Object> payload) {
            return payload;
        }
    }

    @Test
    void unauthenticatedUploadIsRejectedWith401() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", VALID_PNG_BYTES);

        mvc.perform(multipart("/upload").file(file))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void unauthenticatedNotificationsAndClassBookingsAreRejectedWith401() throws Exception {
        mvc.perform(post("/notifications/reset"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/notifications/me"))
                .andExpect(status().isUnauthorized());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/class-bookings/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void spoofedSvgOrHtmlUploadIsRejectedEvenWithImageContentType() throws Exception {
        long filesBefore;
        try (var files = Files.list(tempUploadDir)) {
            filesBefore = files.count();
        }
        byte[] xssPayload = "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "evil.html", "image/png", xssPayload);

        mvc.perform(multipart("/upload").file(file).with(user("qa-member@example.test").roles("MEMBER")))
                .andExpect(status().isBadRequest());

        try (var files = Files.list(tempUploadDir)) {
            assertThat(files.count()).isEqualTo(filesBefore);
        }
    }

    @Test
    void validPngUploadUsesVerifiedExtensionInsteadOfClientFilename() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "evil.html", "image/svg+xml", VALID_PNG_BYTES);

        mvc.perform(multipart("/upload").file(file).with(user("qa-member@example.test").roles("MEMBER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value("image/png"))
                .andExpect(jsonPath("$.imageUrl", endsWith(".png")))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void malformedJsonBodyReturns400WithoutLeakingInternalClasses() throws Exception {
        mvc.perform(post("/test-json-echo")
                        .with(user("qa-member@example.test").roles("MEMBER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message", not(containsString("jackson"))))
                .andExpect(jsonPath("$.message", not(containsString("java."))));
    }

    @Test
    void exceptionHandlerMapsSecurityConflictAndUnexpectedErrorsSafely() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/test");

        var authRes = exceptionHandler.handleAuthenticationException(
                new BadCredentialsException("Bad credentials"), request);
        assertThat(authRes.getStatusCode().value()).isEqualTo(401);
        assertThat(authRes.getBody()).containsEntry("message", "Bad credentials");

        var conflictRes = exceptionHandler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("duplicate key value violates unique constraint users_email_key"), request);
        assertThat(conflictRes.getStatusCode().value()).isEqualTo(409);
        assertThat(conflictRes.getBody().get("message").toString()).doesNotContain("users_email_key");

        var npeRes = exceptionHandler.handleUnexpectedRuntimeFailure(
                new NullPointerException("sensitive internal field"), request);
        assertThat(npeRes.getStatusCode().value()).isEqualTo(500);
        assertThat(npeRes.getBody()).containsEntry("message", "Internal server error");

        var genericRes = exceptionHandler.handleException(
                new Exception("secret jdbc password"), request);
        assertThat(genericRes.getStatusCode().value()).isEqualTo(500);
        assertThat(genericRes.getBody()).containsEntry("message", "Internal server error");
    }
}
