package com.leanhduc.telegramclone.dto.notification;

import java.time.Instant;

public record NotificationSettingsDto(
        boolean privateEnabled,
        boolean groupEnabled,
        boolean channelEnabled,
        boolean soundEnabled,
        boolean previewEnabled,
        boolean desktopEnabled,
        boolean muteMentionOverride,
        Instant updatedAt
) {
    public static NotificationSettingsDto defaults() {
        return new NotificationSettingsDto(true, true, true, true, true, true, true, null);
    }
}
