package com.leanhduc.telegramclone.service.conversation.query;

import com.leanhduc.telegramclone.model.enums.ConversationType;

import java.time.Instant;
import java.util.UUID;

public record InboxSummaryRow(
        UUID conversationId,
        ConversationType type,
        String title,
        String description,
        UUID avatarMediaId,
        String username,
        boolean isPublic,
        UUID linkedDiscussionGroupId,
        int slowModeDelaySeconds,
        Instant createdAt,
        boolean isMuted,
        Instant mutedUntil,
        String lastMessageBody,
        Instant lastMessageTimestamp,
        UUID lastMessageSenderId,
        int unreadCount,
        int memberCount
) {
}
