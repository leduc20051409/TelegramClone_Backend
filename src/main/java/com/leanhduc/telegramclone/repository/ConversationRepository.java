package com.leanhduc.telegramclone.repository;

import com.leanhduc.telegramclone.model.Conversation;
import com.leanhduc.telegramclone.repository.projection.InboxConversationProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Optional<Conversation> findByUsername(String username);

    Optional<Conversation> findByUsernameIgnoreCase(String username);

    Optional<Conversation> findByLinkedDiscussionGroupId(UUID linkedDiscussionGroupId);

    boolean existsByUsername(String username);

    boolean existsByAvatarMediaId(UUID avatarMediaId);

    @Query("SELECT c FROM Conversation c " +
            "WHERE c.isPublic = true " +
            "AND (LOWER(c.title) LIKE LOWER(CONCAT('%', :query, '%')) " +
            "OR LOWER(c.username) LIKE LOWER(CONCAT('%', :query, '%')))")
    List<Conversation> searchPublicConversations(@Param("query") String query, Pageable pageable);

    @Query("SELECT c FROM Conversation c " +
            "JOIN ConversationMember cm1 ON c.id = cm1.conversation.id " +
            "JOIN ConversationMember cm2 ON c.id = cm2.conversation.id " +
            "WHERE c.type = 'PRIVATE' " +
            "AND cm1.user.id = :user1Id " +
            "AND cm2.user.id = :user2Id")
    Optional<Conversation> findPrivateConversationByUsers(
            @Param("user1Id") UUID user1Id,
            @Param("user2Id") UUID user2Id
    );

    @Query("SELECT DISTINCT c FROM Conversation c " +
            "JOIN ConversationMember cm ON c.id = cm.conversation.id " +
            "WHERE cm.user.id = :userId AND cm.leftAt IS NULL")
    List<Conversation> findAllByMember(@Param("userId") UUID userId);

    @Query(value = "SELECT c.id AS conversationId, " +
            "c.type AS type, " +
            "c.title AS title, " +
            "c.description AS description, " +
            "c.avatar_media_id AS avatarMediaId, " +
            "c.username AS username, " +
            "c.is_public AS isPublic, " +
            "c.linked_discussion_group_id AS linkedDiscussionGroupId, " +
            "COALESCE(c.slow_mode_delay_seconds, 0) AS slowModeDelaySeconds, " +
            "c.created_at AS createdAt, " +
            "cm.is_muted AS isMuted, " +
            "cm.muted_until AS mutedUntil, " +
            "lm.body AS lastMessageBody, " +
            "lm.created_at AS lastMessageTimestamp, " +
            "lm.sender_id AS lastMessageSenderId " +
            "FROM conversation_members cm " +
            "INNER JOIN conversations c ON c.id = cm.conversation_id " +
            "LEFT JOIN LATERAL ( " +
            "    SELECT m.body, m.created_at, m.sender_id " +
            "    FROM messages m " +
            "    WHERE m.conversation_id = c.id AND m.deleted = false " +
            "    ORDER BY m.id DESC " +
            "    LIMIT 1 " +
            ") lm ON true " +
            "WHERE cm.user_id = :userId AND cm.left_at IS NULL " +
            "ORDER BY COALESCE(lm.created_at, c.created_at) DESC",
            nativeQuery = true)
    List<InboxConversationProjection> findInboxSummariesByUserId(@Param("userId") UUID userId);

    @Query(value = "SELECT c.id AS conversationId, " +
            "c.type AS type, " +
            "c.title AS title, " +
            "c.description AS description, " +
            "c.avatar_media_id AS avatarMediaId, " +
            "c.username AS username, " +
            "c.is_public AS isPublic, " +
            "c.linked_discussion_group_id AS linkedDiscussionGroupId, " +
            "COALESCE(c.slow_mode_delay_seconds, 0) AS slowModeDelaySeconds, " +
            "c.created_at AS createdAt, " +
            "cm.is_muted AS isMuted, " +
            "cm.muted_until AS mutedUntil, " +
            "lm.body AS lastMessageBody, " +
            "lm.created_at AS lastMessageTimestamp, " +
            "lm.sender_id AS lastMessageSenderId " +
            "FROM conversations c " +
            "LEFT JOIN conversation_members cm " +
            "    ON cm.conversation_id = c.id AND cm.user_id = :userId AND cm.left_at IS NULL " +
            "LEFT JOIN LATERAL ( " +
            "    SELECT m.body, m.created_at, m.sender_id " +
            "    FROM messages m " +
            "    WHERE m.conversation_id = c.id AND m.deleted = false " +
            "    ORDER BY m.id DESC " +
            "    LIMIT 1 " +
            ") lm ON true " +
            "WHERE c.id = :conversationId",
            nativeQuery = true)
    Optional<InboxConversationProjection> findInboxSummaryByUserIdAndConversationId(
            @Param("userId") UUID userId,
            @Param("conversationId") UUID conversationId
    );

    @Modifying
    @Query(value = "DELETE FROM pinned_messages WHERE conversation_id = :conversationId", nativeQuery = true)
    void deletePinnedMessagesByConversationId(@Param("conversationId") UUID conversationId);

    @Modifying
    @Query(value = "DELETE FROM unread_counters WHERE conversation_id = :conversationId", nativeQuery = true)
    void deleteUnreadCountersByConversationId(@Param("conversationId") UUID conversationId);

    @Modifying
    @Query(value = "DELETE FROM message_media WHERE message_id IN (SELECT id FROM messages WHERE conversation_id = :conversationId)", nativeQuery = true)
    void deleteMessageMediaByConversationId(@Param("conversationId") UUID conversationId);

    @Modifying
    @Query(value = "DELETE FROM message_reactions WHERE message_id IN (SELECT id FROM messages WHERE conversation_id = :conversationId)", nativeQuery = true)
    void deleteMessageReactionsByConversationId(@Param("conversationId") UUID conversationId);

    @Modifying
    @Query(value = "DELETE FROM message_post_views WHERE message_id IN (SELECT id FROM messages WHERE conversation_id = :conversationId)", nativeQuery = true)
    void deleteMessagePostViewsByConversationId(@Param("conversationId") UUID conversationId);

    @Modifying
    @Query(value = "DELETE FROM conversation_members WHERE conversation_id = :conversationId", nativeQuery = true)
    void deleteConversationMembersByConversationId(@Param("conversationId") UUID conversationId);

    @Modifying
    @Query(value = "DELETE FROM messages WHERE conversation_id = :conversationId", nativeQuery = true)
    void deleteMessagesByConversationId(@Param("conversationId") UUID conversationId);
}