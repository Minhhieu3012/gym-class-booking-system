package com.gym.gym_booking.service;

import com.gym.gym_booking.dto.chat.ChatMessageDTO;
import com.gym.gym_booking.dto.chat.ConversationItemDTO;
import com.gym.gym_booking.dto.chat.SendMessagePayloadDTO;
import com.gym.gym_booking.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface ChatService {
    User resolveUser(String username);
    List<ConversationItemDTO> getConversations(User currentUser);
    Page<ChatMessageDTO> getMessages(User currentUser, Long partnerId, Pageable pageable);
    ChatMessageDTO sendMessage(User sender, SendMessagePayloadDTO payload);
    void markAsRead(Long messageId, User currentUser);
    boolean isChatAllowed(User user1, User user2);
}
