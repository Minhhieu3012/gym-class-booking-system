package com.gym.gym_booking.repository;

import com.gym.gym_booking.entity.ChatMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("SELECT m FROM ChatMessage m WHERE " +
           "(m.sender.id = :u1 AND m.receiver.id = :u2) OR " +
           "(m.sender.id = :u2 AND m.receiver.id = :u1) " +
           "ORDER BY m.sentAt DESC")
    Page<ChatMessage> findMessagesBetweenUsers(
            @Param("u1") Long u1,
            @Param("u2") Long u2,
            Pageable pageable
    );

    @Query("SELECT m FROM ChatMessage m WHERE " +
           "(m.sender.id = :u1 AND m.receiver.id = :u2) OR " +
           "(m.sender.id = :u2 AND m.receiver.id = :u1) " +
           "ORDER BY m.sentAt DESC LIMIT 1")
    Optional<ChatMessage> findLatestMessageBetweenUsers(
            @Param("u1") Long u1,
            @Param("u2") Long u2
    );

    @Query(value = """
            SELECT id, content, image_url, sent_at, read_at, sender_id, receiver_id
            FROM (
                SELECT m.id, m.content, m.image_url, m.sent_at, m.read_at, m.sender_id, m.receiver_id,
                       ROW_NUMBER() OVER (
                           PARTITION BY CASE WHEN m.sender_id = :userId THEN m.receiver_id ELSE m.sender_id END
                           ORDER BY m.sent_at DESC, m.id DESC
                       ) AS rn
                FROM chat_messages m
                WHERE (m.sender_id = :userId AND m.receiver_id IN (:partnerIds))
                   OR (m.receiver_id = :userId AND m.sender_id IN (:partnerIds))
            ) ranked
            WHERE rn = 1
            """, nativeQuery = true)
    List<ChatMessage> findLatestMessagesForPartners(
            @Param("userId") Long userId,
            @Param("partnerIds") Collection<Long> partnerIds
    );

    @Query("""
            SELECT m.sender.id, COUNT(m)
            FROM ChatMessage m
            WHERE m.receiver.id = :receiverId
              AND m.sender.id IN :senderIds
              AND m.readAt IS NULL
            GROUP BY m.sender.id
            """)
    List<Object[]> countUnreadBySenderIds(
            @Param("receiverId") Long receiverId,
            @Param("senderIds") Collection<Long> senderIds
    );

    long countBySenderIdAndReceiverIdAndReadAtIsNull(Long senderId, Long receiverId);
}