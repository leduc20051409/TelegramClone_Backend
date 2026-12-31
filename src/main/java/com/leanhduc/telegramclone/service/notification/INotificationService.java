package com.leanhduc.telegramclone.service.notification;

import com.leanhduc.telegramclone.dto.notification.NotificationSettingsDto;
import com.leanhduc.telegramclone.dto.notification.RegisterPushTokenRequest;
import com.leanhduc.telegramclone.dto.notification.UpdateNotificationSettingsRequest;

import java.util.Collection;
import java.util.UUID;

public interface INotificationService {

    NotificationSettingsDto getSettings(UUID userId);

    NotificationSettingsDto updateSettings(UUID userId, UpdateNotificationSettingsRequest request);

    void registerPushToken(UUID userId, RegisterPushTokenRequest request);

    void unregisterPushToken(UUID userId, String token);

    int deleteInvalidTokens(Collection<String> tokens);
}
