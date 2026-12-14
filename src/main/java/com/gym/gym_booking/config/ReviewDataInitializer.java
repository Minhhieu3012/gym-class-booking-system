package com.gym.gym_booking.config;

import com.gym.gym_booking.entity.Review;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.ReviewRepository;
import com.gym.gym_booking.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Component
@Profile("demo")
@Order(2)
public class ReviewDataInitializer implements CommandLineRunner {

    private final ReviewRepository reviews;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public ReviewDataInitializer(ReviewRepository reviews, UserRepository users, PasswordEncoder passwordEncoder) {
        this.reviews = reviews;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        LocalDateTime now = LocalDateTime.now();
        createSample("gym-demo-yoga@example.test", "Hội viên Demo A",
                "Tôi dễ dàng tìm được lớp yoga phù hợp với lịch của mình.", now.minusDays(3));
        createSample("gym-demo-pt@example.test", "Hội viên Demo B",
                "Tôi chọn được khung giờ tập PT và theo dõi lịch hẹn trên trang cá nhân.", now.minusDays(2));
        createSample("gym-demo-package@example.test", "Hội viên Demo C",
                "Tôi có thể theo dõi số lượt tập còn lại trong gói tập.", now.minusDays(1));
    }

    private void createSample(String email, String displayName, String comment, LocalDateTime createdAt) {
        if (users.existsByEmail(email)) {
            return;
        }

        User member = new User();
        member.setEmail(email);
        member.setFullName(displayName);
        member.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        member.setRole(UserRole.MEMBER);
        member.setStatus(UserStatus.LOCKED);

        Review review = new Review();
        review.setMember(users.save(member));
        review.setRating(5);
        review.setComment(comment);
        review.setHidden(false);
        review.setCreatedAt(createdAt);
        reviews.save(review);
    }
}
