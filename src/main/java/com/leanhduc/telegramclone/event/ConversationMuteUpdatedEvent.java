package com.leanhduc.telegramclone.event;

import com.leanhduc.telegramclone.dto.notification.ConversationMuteResponse;

import java.util.UUID;

public record ConversationMuteUpdatedEvent(
        UUID userId,
        ConversationMuteResponse payload
) {
}
