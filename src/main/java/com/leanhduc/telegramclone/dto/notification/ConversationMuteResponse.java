package com.leanhduc.telegramclone.dto.notification;

import java.time.Instant;
import java.util.UUID;

public record ConversationMuteResponse(
        UUID conversationId,
        boolean isMuted,
        Instant mutedUntil
) {
}
