package com.leanhduc.telegramclone.service.notification;

import com.leanhduc.telegramclone.dto.notification.NotificationSettingsDto;
import com.leanhduc.telegramclone.dto.notification.RegisterPushTokenRequest;
import com.leanhduc.telegramclone.dto.notification.UpdateNotificationSettingsRequest;
import com.leanhduc.telegramclone.event.NotificationSettingsUpdatedEvent;
import com.leanhduc.telegramclone.model.PushToken;
import com.leanhduc.telegramclone.model.User;
import com.leanhduc.telegramclone.model.UserNotificationSettings;
import com.leanhduc.telegramclone.model.enums.PushPlatform;
import com.leanhduc.telegramclone.repository.PushTokenRepository;
import com.leanhduc.telegramclone.repository.UserNotificationSettingsRepository;
import com.leanhduc.telegramclone.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private UserNotificationSettingsRepository settingsRepository;
    @Mock
    private PushTokenRepository pushTokenRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    @DisplayName("Returns default settings without writing to DB when user has no persisted settings")
    void getSettings_returnsDefaultsWithoutDbWrite() {
        UUID userId = UUID.randomUUID();
        when(settingsRepository.findById(userId)).thenReturn(Optional.empty());

        NotificationSettingsDto result = notificationService.getSettings(userId);

        assertTrue(result.privateEnabled());
        assertTrue(result.groupEnabled());
        assertTrue(result.channelEnabled());
        assertTrue(result.soundEnabled());
        assertTrue(result.previewEnabled());
        assertTrue(result.desktopEnabled());
        assertTrue(result.muteMentionOverride());
        verify(settingsRepository, never()).save(any());
    }

    @Test
    @DisplayName("Partial update creates settings row, preserves defaults, and publishes STOMP sync event")
    void updateSettings_partialUpdateAndPublishesEvent() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).username("alice").build();
        when(settingsRepository.findById(userId)).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(settingsRepository.save(any(UserNotificationSettings.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        UpdateNotificationSettingsRequest request = new UpdateNotificationSettingsRequest(
                null, false, null, false, false, null, null
        );

        NotificationSettingsDto updated = notificationService.updateSettings(userId, request);

        assertTrue(updated.privateEnabled());
        assertFalse(updated.groupEnabled());
        assertTrue(updated.channelEnabled());
        assertFalse(updated.soundEnabled());
        assertFalse(updated.previewEnabled());
        assertTrue(updated.desktopEnabled());

        ArgumentCaptor<NotificationSettingsUpdatedEvent> eventCaptor =
                ArgumentCaptor.forClass(NotificationSettingsUpdatedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(userId, eventCaptor.getValue().userId());
        assertFalse(eventCaptor.getValue().settings().previewEnabled());
    }

    @Test
    @DisplayName("Upsert transfers existing token ownership from User A to User B on shared browser")
    void registerPushToken_transfersOwnershipOnSharedDevice() {
        UUID userAId = UUID.randomUUID();
        UUID userBId = UUID.randomUUID();
        User userA = User.builder().id(userAId).username("alice").build();
        User userB = User.builder().id(userBId).username("bob").build();

        PushToken existing = PushToken.builder()
                .id(UUID.randomUUID())
                .user(userA)
                .token("fcm-token-shared")
                .platform(PushPlatform.WEB)
                .lastSeenAt(Instant.now().minusSeconds(3600))
                .build();

        when(userRepository.findById(userBId)).thenReturn(Optional.of(userB));
        when(pushTokenRepository.findByToken("fcm-token-shared")).thenReturn(Optional.of(existing));
        when(pushTokenRepository.save(any(PushToken.class))).thenAnswer(inv -> inv.getArgument(0));
        when(pushTokenRepository.findByUserIdOrderByLastSeenAtAsc(userBId)).thenReturn(List.of(existing));

        notificationService.registerPushToken(
                userBId,
                new RegisterPushTokenRequest("  fcm-token-shared  ", PushPlatform.WEB, "Chrome Windows")
        );

        assertEquals(userBId, existing.getUser().getId());
        assertEquals("Chrome Windows", existing.getDeviceInfo());
        verify(pushTokenRepository).save(existing);
    }

    @Test
    @DisplayName("Enforces per-user token cap by deleting oldest tokens")
    void registerPushToken_evictsOldestTokensAboveCap() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).username("alice").build();
        ReflectionTestUtils.setField(notificationService, "maxTokensPerUser", 2);

        PushToken oldest = PushToken.builder().id(UUID.randomUUID()).user(user).token("tok-1")
                .platform(PushPlatform.WEB).lastSeenAt(Instant.now().minusSeconds(300)).build();
        PushToken middle = PushToken.builder().id(UUID.randomUUID()).user(user).token("tok-2")
                .platform(PushPlatform.WEB).lastSeenAt(Instant.now().minusSeconds(100)).build();
        PushToken newest = PushToken.builder().id(UUID.randomUUID()).user(user).token("tok-3")
                .platform(PushPlatform.ANDROID).lastSeenAt(Instant.now()).build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(pushTokenRepository.findByToken("tok-3")).thenReturn(Optional.empty());
        when(pushTokenRepository.save(any(PushToken.class))).thenReturn(newest);
        when(pushTokenRepository.findByUserIdOrderByLastSeenAtAsc(userId))
                .thenReturn(new ArrayList<>(List.of(oldest, middle, newest)));

        notificationService.registerPushToken(
                userId,
                new RegisterPushTokenRequest("tok-3", PushPlatform.ANDROID, "Pixel")
        );

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PushToken>> deletedCaptor = ArgumentCaptor.forClass(List.class);
        verify(pushTokenRepository).deleteAllInBatch(deletedCaptor.capture());
        assertEquals(1, deletedCaptor.getValue().size());
        assertEquals("tok-1", deletedCaptor.getValue().get(0).getToken());
    }

    @Test
    @DisplayName("Unregisters user token and deletes invalid tokens reported by FCM")
    void unregisterAndDeleteInvalidTokens() {
        UUID userId = UUID.randomUUID();
        when(pushTokenRepository.deleteByTokenIn(List.of("dead-1", "dead-2"))).thenReturn(2);

        notificationService.unregisterPushToken(userId, " tok-logout ");
        int deleted = notificationService.deleteInvalidTokens(List.of("dead-1", "dead-2"));

        verify(pushTokenRepository).deleteByUserIdAndToken(userId, "tok-logout");
        assertEquals(2, deleted);
    }
}
