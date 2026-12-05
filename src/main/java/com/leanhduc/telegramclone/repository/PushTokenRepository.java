package com.leanhduc.telegramclone.repository;

import com.leanhduc.telegramclone.model.PushToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PushTokenRepository extends JpaRepository<PushToken, UUID> {

    interface EligiblePushRecipient {
        UUID getTokenId();
        UUID getUserId();
        String getToken();
        boolean getPreviewEnabled();
    }

    Optional<PushToken> findByToken(String token);

    List<PushToken> findByUserIdOrderByLastSeenAtAsc(UUID userId);

    void deleteByUserIdAndToken(UUID userId, String token);

    @Modifying
    @Query("DELETE FROM PushToken pt WHERE pt.token IN :tokens")
    int deleteByTokenIn(@Param("tokens") Collection<String> tokens);

    @Query(value = """
            SELECT pt.id AS "tokenId",
                   cm.user_id AS "userId",
                   pt.token AS "token",
                   COALESCE(uns.preview_enabled, true) AS "previewEnabled"
            FROM push_tokens pt
            JOIN conversation_members cm ON cm.user_id = pt.user_id
            LEFT JOIN user_notification_settings uns ON uns.user_id = cm.user_id
            LEFT JOIN unread_counters uc ON uc.conversation_id = cm.conversation_id AND uc.user_id = cm.user_id
            LEFT JOIN contacts blk ON blk.owner_id = cm.user_id AND blk.contact_id = :senderId
            WHERE cm.conversation_id = :conversationId
              AND cm.left_at IS NULL
              AND cm.user_id <> :senderId
              AND COALESCE(blk.is_blocked, false) = false
              AND ((cm.muted_until IS NULL AND cm.is_muted = false)
                   OR (cm.muted_until IS NOT NULL AND cm.muted_until <= :now))
              AND (uc.last_read_message_id IS NULL OR uc.last_read_message_id < :messageId)
              AND (
                   (:conversationType = 'PRIVATE' AND COALESCE(uns.private_enabled, true) = true)
                OR (:conversationType = 'GROUP' AND COALESCE(uns.group_enabled, true) = true)
                OR (:conversationType = 'CHANNEL' AND COALESCE(uns.channel_enabled, true) = true)
              )
              AND pt.id > :afterTokenId
            ORDER BY pt.id ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<EligiblePushRecipient> findEligiblePushRecipients(
            @Param("conversationId") UUID conversationId,
            @Param("senderId") UUID senderId,
            @Param("messageId") Long messageId,
            @Param("conversationType") String conversationType,
            @Param("now") Instant now,
            @Param("afterTokenId") UUID afterTokenId,
            @Param("limit") int limit
    );
}
