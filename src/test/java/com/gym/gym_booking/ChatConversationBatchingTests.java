package com.gym.gym_booking;

import com.gym.gym_booking.entity.ChatMessage;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.ChatMessageRepository;
import com.gym.gym_booking.repository.UserRepository;
import com.gym.gym_booking.service.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class ChatConversationBatchingTests {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChatMessageRepository chatMessageRepository;

    @Autowired
    private ChatService chatService;

    @Test
    void batchedQueriesReturnLatestMessageAndUnreadCountPerPartnerOnPostgres() {
        String suffix = UUID.randomUUID().toString();
        User admin = saveUser("chat-admin-" + suffix + "@example.test", UserRole.ADMIN);
        User memberA = saveUser("chat-a-" + suffix + "@example.test", UserRole.MEMBER);
        User memberB = saveUser("chat-b-" + suffix + "@example.test", UserRole.MEMBER);

        LocalDateTime t1 = LocalDateTime.of(2026, 12, 16, 8, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 16, 9, 0);
        LocalDateTime t3 = LocalDateTime.of(2026, 12, 16, 10, 0);

        saveMessage(memberA, admin, "Old A", t1, null);
        saveMessage(memberA, admin, "Newest A", t2, null);
        saveMessage(memberB, admin, "Read B", t1, t2);
        saveMessage(admin, memberB, "Reply to B", t3, null);

        List<ChatMessage> latest = chatMessageRepository.findLatestMessagesForPartners(
                admin.getId(), List.of(memberA.getId(), memberB.getId()));
        assertThat(latest).hasSize(2);
        assertThat(latest).extracting(ChatMessage::getContent)
                .containsExactlyInAnyOrder("Newest A", "Reply to B");

        var conversations = chatService.getConversations(admin).stream()
                .filter(c -> c.getUserId().equals(memberA.getId()) || c.getUserId().equals(memberB.getId()))
                .toList();

        assertThat(conversations).hasSize(2);
        assertThat(conversations.get(0).getUserId()).isEqualTo(memberB.getId());
        assertThat(conversations.get(0).getLastMessage()).isEqualTo("Reply to B");
        assertThat(conversations.get(0).getUnreadCount()).isZero();
        assertThat(conversations.get(1).getUserId()).isEqualTo(memberA.getId());
        assertThat(conversations.get(1).getLastMessage()).isEqualTo("Newest A");
        assertThat(conversations.get(1).getUnreadCount()).isEqualTo(2);
    }

    private User saveUser(String email, UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(email);
        u.setPassword("unused-test-password");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u);
    }

    private void saveMessage(User sender, User receiver, String content, LocalDateTime sentAt, LocalDateTime readAt) {
        ChatMessage m = new ChatMessage();
        m.setSender(sender);
        m.setReceiver(receiver);
        m.setContent(content);
        m.setSentAt(sentAt);
        m.setReadAt(readAt);
        chatMessageRepository.save(m);
    }
}
