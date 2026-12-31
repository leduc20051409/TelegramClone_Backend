package com.leanhduc.telegramclone.dto.notification;

public record UpdateNotificationSettingsRequest(
        Boolean privateEnabled,
        Boolean groupEnabled,
        Boolean channelEnabled,
        Boolean soundEnabled,
        Boolean previewEnabled,
        Boolean desktopEnabled,
        Boolean muteMentionOverride
) {
}
