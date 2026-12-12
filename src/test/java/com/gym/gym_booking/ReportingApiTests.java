package com.gym.gym_booking;

import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReportingApiTests {
    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private com.gym.gym_booking.repository.FeedbackRepository feedbacks;

    @Test void memberSubmitsAndAdminFiltersAndResolvesFeedback() throws Exception {
        var member = new User();
        member.setEmail(UUID.randomUUID() + "@example.test");
        member.setFullName("Feedback QA");
        member.setPassword("unused");
        member.setRole(UserRole.MEMBER);
        member.setStatus(UserStatus.ACTIVE);
        users.saveAndFlush(member);
        mvc.perform(post("/feedbacks").with(user(member.getEmail()).roles("MEMBER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"App Issue","subject":"Booking","description":"Cannot see a booking",
                                "attachmentUrl":"https://example.test/image.png"}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.memberId").value(member.getId()))
                .andExpect(jsonPath("$.status").value("OPEN"));
        long id = feedbacks.findAll().stream().filter(item -> item.getMember().getId().equals(member.getId())).findFirst().orElseThrow().getId();
        mvc.perform(get("/feedbacks").with(user(member.getEmail()).roles("MEMBER")))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/feedbacks/{id}/status", id).with(user(member.getEmail()).roles("MEMBER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/feedbacks/{id}/status", id).with(user("qa").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\",\"adminNote\":\"Verified\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.adminNote").value("Verified"));
        mvc.perform(get("/feedbacks").with(user("qa").roles("ADMIN"))
                        .param("category", "app issue").param("status", "RESOLVED").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].attachmentUrl").value("https://example.test/image.png"));
        mvc.perform(get("/feedbacks").with(user("qa").roles("ADMIN")).param("status", "OPEN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test void invalidFeedbackAndMissingIdAreReported() throws Exception {
        mvc.perform(post("/feedbacks").with(user("qa").roles("MEMBER")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"App Issue\",\"subject\":\"Booking\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/feedbacks").with(user("qa").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"App Issue\",\"subject\":\"Booking\",\"description\":\"Full description\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/feedbacks/{id}/status", Long.MAX_VALUE).with(user("qa").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isNotFound());
    }

    @Test void reportsRejectInvalidParametersAndEnforceAdminAccess() throws Exception {
        mvc.perform(get("/admin/analytics/top-performers").with(user("qa").roles("MEMBER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/analytics/trends").with(user("qa").roles("ADMIN")).param("period", "YEARLY"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/analytics/trends").with(user("qa").roles("ADMIN"))
                        .param("from", "2040-03-02").param("to", "2040-03-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/analytics/top-performers").with(user("qa").roles("ADMIN")).param("limit", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test void unmappedResourceReturnsNotFound() throws Exception {
        mvc.perform(get("/nonexistent-reports-check").with(user("qa").roles("ADMIN")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.path").value("/nonexistent-reports-check"));
    }
}
