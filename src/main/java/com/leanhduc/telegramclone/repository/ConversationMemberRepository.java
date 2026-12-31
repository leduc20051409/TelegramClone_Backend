package com.leanhduc.telegramclone.repository;

import com.leanhduc.telegramclone.model.ConversationMember;
import com.leanhduc.telegramclone.model.ConversationMemberId;
import com.leanhduc.telegramclone.repository.projection.ConversationCountProjection;
import com.leanhduc.telegramclone.repository.projection.PrivateParticipantProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ConversationMemberRepository extends JpaRepository<ConversationMember, ConversationMemberId> {

    List<ConversationMember> findByConversationIdAndLeftAtIsNull(UUID conversationId);

    @Query("SELECT cm.id.userId FROM ConversationMember cm " +
           "WHERE cm.id.conversationId = :conversationId AND cm.leftAt IS NULL")
    List<UUID> findActiveUserIdsByConversationId(@Param("conversationId") UUID conversationId);

    long countByConversationIdAndLeftAtIsNull(UUID conversationId);

    boolean existsByConversationIdAndUserIdAndLeftAtIsNull(UUID conversationId, UUID userId);

    Optional<ConversationMember> findByConversationIdAndUserIdAndLeftAtIsNull(UUID conversationId, UUID userId);

    @Query("SELECT DISTINCT m2.user.id FROM ConversationMember m1 " +
           "JOIN ConversationMember m2 ON m1.conversation.id = m2.conversation.id " +
           "WHERE m1.user.id = :userId AND m2.user.id != :userId AND m1.leftAt IS NULL AND m2.leftAt IS NULL")
    List<UUID> findRelatedUserIds(@Param("userId") UUID userId);

    @Query(value = "SELECT cm.conversation_id AS conversationId, COUNT(*) AS countValue " +
           "FROM conversation_members cm " +
           "WHERE cm.conversation_id IN (:conversationIds) AND cm.left_at IS NULL " +
           "GROUP BY cm.conversation_id",
           nativeQuery = true)
    List<ConversationCountProjection> countActiveMembersByConversationIds(
            @Param("conversationIds") Collection<UUID> conversationIds
    );

    @Query(value = "SELECT cm.conversation_id AS conversationId, " +
           "u.id AS userId, " +
           "u.username AS username, " +
           "u.display_name AS displayName, " +
           "u.bio AS bio, " +
           "u.avatar_media_id AS avatarMediaId, " +
           "u.role AS userRole, " +
           "cm.role AS groupRole, " +
           "u.last_seen AS lastSeen " +
           "FROM conversation_members cm " +
           "INNER JOIN users u ON u.id = cm.user_id " +
           "WHERE cm.conversation_id IN (:conversationIds) AND cm.left_at IS NULL",
           nativeQuery = true)
    List<PrivateParticipantProjection> findPrivateParticipantsByConversationIds(
            @Param("conversationIds") Collection<UUID> conversationIds
    );

    @Query("SELECT cm FROM ConversationMember cm JOIN FETCH cm.user " +
           "WHERE cm.id.conversationId = :conversationId AND cm.leftAt IS NULL")
    List<ConversationMember> findActiveMembersWithUserByConversationId(@Param("conversationId") UUID conversationId);
}
