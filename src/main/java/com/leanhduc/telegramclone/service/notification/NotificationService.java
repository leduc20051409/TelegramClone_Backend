package com.leanhduc.telegramclone.service.notification;

import com.leanhduc.telegramclone.dto.notification.NotificationSettingsDto;
import com.leanhduc.telegramclone.dto.notification.RegisterPushTokenRequest;
import com.leanhduc.telegramclone.dto.notification.UpdateNotificationSettingsRequest;
import com.leanhduc.telegramclone.event.NotificationSettingsUpdatedEvent;
import com.leanhduc.telegramclone.exception.BusinessException;
import com.leanhduc.telegramclone.exception.ErrorCode;
import com.leanhduc.telegramclone.model.PushToken;
import com.leanhduc.telegramclone.model.User;
import com.leanhduc.telegramclone.model.UserNotificationSettings;
import com.leanhduc.telegramclone.repository.PushTokenRepository;
import com.leanhduc.telegramclone.repository.UserNotificationSettingsRepository;
import com.leanhduc.telegramclone.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService implements INotificationService {

    private final UserNotificationSettingsRepository settingsRepository;
    private final PushTokenRepository pushTokenRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${app.notification.max-tokens-per-user:10}")
    private int maxTokensPerUser = 10;

    @Override
    @Transactional(readOnly = true)
    public NotificationSettingsDto getSettings(UUID userId) {
        return settingsRepository.findById(userId)
                .map(this::toDto)
                .orElseGet(NotificationSettingsDto::defaults);
    }

    @Override
    @Transactional
    public NotificationSettingsDto updateSettings(UUID userId, UpdateNotificationSettingsRequest request) {
        UserNotificationSettings settings = settingsRepository.findById(userId)
                .orElseGet(() -> {
                    User user = userRepository.findById(userId)
                            .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
                    return UserNotificationSettings.builder()
                            .user(user)
                            .build();
                });

        if (request != null) {
            if (request.privateEnabled() != null) {
                settings.setPrivateEnabled(request.privateEnabled());
            }
            if (request.groupEnabled() != null) {
                settings.setGroupEnabled(request.groupEnabled());
            }
            if (request.channelEnabled() != null) {
                settings.setChannelEnabled(request.channelEnabled());
            }
            if (request.soundEnabled() != null) {
                settings.setSoundEnabled(request.soundEnabled());
            }
            if (request.previewEnabled() != null) {
                settings.setPreviewEnabled(request.previewEnabled());
            }
            if (request.desktopEnabled() != null) {
                settings.setDesktopEnabled(request.desktopEnabled());
            }
            if (request.muteMentionOverride() != null) {
                settings.setMuteMentionOverride(request.muteMentionOverride());
            }
        }

        UserNotificationSettings saved = settingsRepository.save(settings);
        NotificationSettingsDto dto = toDto(saved);
        eventPublisher.publishEvent(new NotificationSettingsUpdatedEvent(userId, dto));
        return dto;
    }

    @Override
    @Transactional
    public void registerPushToken(UUID userId, RegisterPushTokenRequest request) {
        if (request == null || request.token() == null || request.token().isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PUSH_TOKEN);
        }

        String trimmedToken = request.token().trim();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        Instant now = Instant.now();

        PushToken pushToken = pushTokenRepository.findByToken(trimmedToken)
                .map(existing -> {
                    // Transfer ownership when a different account signs into the same browser/device.
                    existing.setUser(user);
                    existing.setPlatform(request.platform());
                    existing.setDeviceInfo(request.deviceInfo());
                    existing.setLastSeenAt(now);
                    return existing;
                })
                .orElseGet(() -> PushToken.builder()
                        .user(user)
                        .token(trimmedToken)
                        .platform(request.platform())
                        .deviceInfo(request.deviceInfo())
                        .lastSeenAt(now)
                        .build());

        PushToken saved = pushTokenRepository.save(pushToken);
        enforceMaxTokensPerUser(userId, saved.getToken());
    }

    @Override
    @Transactional
    public void unregisterPushToken(UUID userId, String token) {
        if (token == null || token.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PUSH_TOKEN);
        }
        pushTokenRepository.deleteByUserIdAndToken(userId, token.trim());
    }

    @Override
    @Transactional
    public int deleteInvalidTokens(Collection<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return 0;
        }
        return pushTokenRepository.deleteByTokenIn(tokens);
    }

    private void enforceMaxTokensPerUser(UUID userId, String currentToken) {
        int cap = Math.max(1, maxTokensPerUser);
        List<PushToken> userTokens = pushTokenRepository.findByUserIdOrderByLastSeenAtAsc(userId);
        if (userTokens.size() <= cap) {
            return;
        }

        int excess = userTokens.size() - cap;
        List<PushToken> toDelete = new ArrayList<>(excess);
        for (PushToken candidate : userTokens) {
            if (toDelete.size() >= excess) {
                break;
            }
            if (!candidate.getToken().equals(currentToken)) {
                toDelete.add(candidate);
            }
        }
        if (!toDelete.isEmpty()) {
            pushTokenRepository.deleteAllInBatch(toDelete);
        }
    }

    private NotificationSettingsDto toDto(UserNotificationSettings entity) {
        return new NotificationSettingsDto(
                entity.isPrivateEnabled(),
                entity.isGroupEnabled(),
                entity.isChannelEnabled(),
                entity.isSoundEnabled(),
                entity.isPreviewEnabled(),
                entity.isDesktopEnabled(),
                entity.isMuteMentionOverride(),
                entity.getUpdatedAt()
        );
    }
}
