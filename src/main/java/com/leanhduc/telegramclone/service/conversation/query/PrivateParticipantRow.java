package com.leanhduc.telegramclone.service.conversation.query;

import com.leanhduc.telegramclone.model.enums.RoleUser;

import java.time.Instant;
import java.util.UUID;

public record PrivateParticipantRow(
        UUID conversationId,
        UUID userId,
        String username,
        String displayName,
        String bio,
        UUID avatarMediaId,
        RoleUser userRole,
        String groupRole,
        Instant lastSeen
) {
}
