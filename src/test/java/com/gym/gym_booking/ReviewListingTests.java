package com.gym.gym_booking;

import com.gym.gym_booking.controller.ReviewController;
import com.gym.gym_booking.entity.ClassBooking;
import com.gym.gym_booking.entity.Review;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.repository.ClassBookingRepository;
import com.gym.gym_booking.repository.PTBookingRepository;
import com.gym.gym_booking.repository.ReviewRepository;
import com.gym.gym_booking.service.ReviewService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReviewListingTests {
    private static final String MEMBER_EMAIL = "reviewer@example.test";

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        ReviewRepository reviews = mock(ReviewRepository.class);
        Review publicReview = review(1L, false);
        Review hiddenReview = review(2L, true);
        hiddenReview.setClassBooking(new ClassBooking());
        when(reviews.findAllFiltered(eq(5), eq(false), any()))
                .thenAnswer(request -> new PageImpl<>(List.of(publicReview), request.getArgument(2), 1));
        when(reviews.findAllFiltered(eq(5), eq(true), any()))
                .thenAnswer(request -> new PageImpl<>(List.of(hiddenReview), request.getArgument(2), 1));

        mvc = MockMvcBuilders.standaloneSetup(new ReviewController(new ReviewService(
                        reviews, mock(ClassBookingRepository.class), mock(PTBookingRepository.class))))
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GUEST", "MEMBER", "TRAINER"})
    void publicListingOmitsMemberEmail(String caller) throws Exception {
        MockHttpServletRequestBuilder request = get("/reviews").param("rating", "5").param("hidden", "true");
        if (!caller.equals("GUEST")) {
            request.principal(authenticatedAs(caller));
        }

        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].hidden").value(false))
                .andExpect(jsonPath("$.content[0].demo").value(true))
                .andExpect(jsonPath("$.content[0].rating").value(5))
                .andExpect(jsonPath("$.content[0].comment").value("A pleasant class"))
                .andExpect(jsonPath("$.content[0].memberName").value("Sample Member"))
                .andExpect(jsonPath("$.content[0].memberAvatar").value("/uploads/sample-avatar.jpg"))
                .andExpect(jsonPath("$.content[0].memberEmail").doesNotHaveJsonPath());
    }

    @Test
    void adminListingRetainsEmailAndHiddenFilter() throws Exception {
        mvc.perform(get("/reviews").param("rating", "5").param("hidden", "true")
                        .principal(authenticatedAs("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].hidden").value(true))
                .andExpect(jsonPath("$.content[0].demo").value(false))
                .andExpect(jsonPath("$.content[0].memberEmail").value(MEMBER_EMAIL));
    }

    private UsernamePasswordAuthenticationToken authenticatedAs(String role) {
        return UsernamePasswordAuthenticationToken.authenticated("test-user", "",
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private Review review(long id, boolean hidden) {
        User member = new User();
        member.setFullName("Sample Member");
        member.setEmail(MEMBER_EMAIL);
        member.setAvatarUrl("/uploads/sample-avatar.jpg");

        Review review = new Review();
        review.setId(id);
        review.setMember(member);
        review.setRating(5);
        review.setComment("A pleasant class");
        review.setHidden(hidden);
        review.setCreatedAt(LocalDateTime.of(2026, 12, 1, 12, 0));
        return review;
    }
}
