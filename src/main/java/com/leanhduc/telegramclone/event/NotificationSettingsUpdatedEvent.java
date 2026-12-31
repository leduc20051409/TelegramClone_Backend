package com.leanhduc.telegramclone.event;

import com.leanhduc.telegramclone.dto.notification.NotificationSettingsDto;

import java.util.UUID;

public record NotificationSettingsUpdatedEvent(
        UUID userId,
        NotificationSettingsDto settings
) {
}
