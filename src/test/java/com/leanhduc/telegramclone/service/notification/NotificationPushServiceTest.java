package com.leanhduc.telegramclone.service.notification;

import com.leanhduc.telegramclone.model.Conversation;
import com.leanhduc.telegramclone.model.Message;
import com.leanhduc.telegramclone.model.User;
import com.leanhduc.telegramclone.model.enums.ConversationType;
import com.leanhduc.telegramclone.model.enums.MessageType;
import com.leanhduc.telegramclone.repository.MessageRepository;
import com.leanhduc.telegramclone.repository.PushTokenRepository;
import com.leanhduc.telegramclone.service.Presence.IPresenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationPushServiceTest {

    @Mock
    private MessageRepository messageRepository;
    @Mock
    private PushTokenRepository pushTokenRepository;
    @Mock
    private IPresenceService presenceService;
    @Mock
    private RedisTemplate<String, String> redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private PushGateway pushGateway;
    @Mock
    private INotificationService notificationService;

    @InjectMocks
    private NotificationPushService notificationPushService;

    private UUID convId;
    private UUID senderId;
    private Conversation groupConv;
    private User sender;

    @BeforeEach
    void setUp() {
        convId = UUID.randomUUID();
        senderId = UUID.randomUUID();
        groupConv = Conversation.builder()
                .id(convId)
                .type(ConversationType.GROUP)
                .title("Team")
                .build();
        sender = User.builder()
                .id(senderId)
                .username("alice")
                .displayName("Alice")
                .build();
        ReflectionTestUtils.setField(notificationPushService, "collapseTtlSeconds", 10L);
        ReflectionTestUtils.setField(notificationPushService, "batchSize", 500);
    }

    @Test
    @DisplayName("Skips deleted and SYSTEM messages without querying push tokens")
    void sendForMessage_skipsDeletedAndSystemMessages() {
        Message deletedMsg = Message.builder().id(10L).conversation(groupConv).sender(sender)
                .messageType(MessageType.TEXT).deleted(true).build();
        Message systemMsg = Message.builder().id(11L).conversation(groupConv).sender(sender)
                .messageType(MessageType.SYSTEM).deleted(false).build();

        when(messageRepository.findWithConversationAndSenderById(10L)).thenReturn(Optional.of(deletedMsg));
        when(messageRepository.findWithConversationAndSenderById(11L)).thenReturn(Optional.of(systemMsg));

        notificationPushService.sendForMessage(10L);
        notificationPushService.sendForMessage(11L);

        verifyNoInteractions(pushTokenRepository, presenceService, pushGateway);
    }

    @Test
    @DisplayName("Filters online users and delivers push to all offline devices of same user with 1 collapse lock")
    void sendForMessage_skipsOnlineAndDeliversToAllOfflineDevicesOfSameUser() {
        UUID onlineUser = UUID.randomUUID();
        UUID offlineUser = UUID.randomUUID();
        Message msg = Message.builder().id(55L).conversation(groupConv).sender(sender)
                .messageType(MessageType.TEXT).body("Hello").deleted(false).build();

        PushTokenRepository.EligiblePushRecipient onlineProj = recipient(UUID.randomUUID(), onlineUser, "tok-online", true);
        PushTokenRepository.EligiblePushRecipient off1 = recipient(UUID.randomUUID(), offlineUser, "tok-off-1", true);
        PushTokenRepository.EligiblePushRecipient off2 = recipient(UUID.randomUUID(), offlineUser, "tok-off-2", true);

        when(messageRepository.findWithConversationAndSenderById(55L)).thenReturn(Optional.of(msg));
        when(pushTokenRepository.findEligiblePushRecipients(
                eq(convId), eq(senderId), eq(55L), eq("GROUP"), any(), eq(new UUID(0L, 0L)), eq(500)))
                .thenReturn(List.of(onlineProj, off1, off2));
        when(presenceService.findOnlineUserIds(Set.of(onlineUser, offlineUser))).thenReturn(Set.of(onlineUser));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(
                NotificationPushService.COLLAPSE_KEY_PREFIX + offlineUser + ":" + convId,
                "1",
                Duration.ofSeconds(10)))
                .thenReturn(true);
        when(pushGateway.sendMulticast(anyList(), any(), any()))
                .thenReturn(new PushGateway.PushBatchResult(2, List.of(), 0));

        notificationPushService.sendForMessage(55L);

        verify(valueOperations, times(1)).setIfAbsent(anyString(), eq("1"), eq(Duration.ofSeconds(10)));
        verify(pushGateway).sendMulticast(
                eq(List.of("tok-off-1", "tok-off-2")),
                argThat(p -> p.previewEnabled() && "Alice: Hello".equals(p.body()) && "Team".equals(p.title())),
                eq(offlineUser)
        );
    }

    @Test
    @DisplayName("Splits previewEnabled vs hidden-preview tokens and purges invalid tokens")
    void sendForMessage_splitsPreviewGroupsAndDeletesInvalidTokens() {
        UUID userPreview = UUID.randomUUID();
        UUID userHidden = UUID.randomUUID();
        Message msg = Message.builder().id(88L).conversation(groupConv).sender(sender)
                .messageType(MessageType.TEXT).body("Top secret").deleted(false).build();

        PushTokenRepository.EligiblePushRecipient p1 = recipient(UUID.randomUUID(), userPreview, "tok-prev", true);
        PushTokenRepository.EligiblePushRecipient p2 = recipient(UUID.randomUUID(), userHidden, "tok-hide", false);

        when(messageRepository.findWithConversationAndSenderById(88L)).thenReturn(Optional.of(msg));
        when(pushTokenRepository.findEligiblePushRecipients(
                eq(convId), eq(senderId), eq(88L), eq("GROUP"), any(), eq(new UUID(0L, 0L)), eq(500)))
                .thenReturn(List.of(p1, p2));
        when(presenceService.findOnlineUserIds(anyCollection())).thenReturn(Set.of());
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), eq("1"), any())).thenReturn(true);

        when(pushGateway.sendMulticast(eq(List.of("tok-prev")), any(), eq(userPreview)))
                .thenReturn(new PushGateway.PushBatchResult(1, List.of(), 0));
        when(pushGateway.sendMulticast(eq(List.of("tok-hide")), any(), eq(userHidden)))
                .thenReturn(new PushGateway.PushBatchResult(0, List.of("tok-hide"), 0));

        notificationPushService.sendForMessage(88L);

        ArgumentCaptor<PushGateway.PushPayload> hiddenPayload = ArgumentCaptor.forClass(PushGateway.PushPayload.class);
        verify(pushGateway).sendMulticast(eq(List.of("tok-hide")), hiddenPayload.capture(), eq(userHidden));
        assertFalse(hiddenPayload.getValue().previewEnabled());

        verify(notificationService).deleteInvalidTokens(List.of("tok-hide"));
    }

    @Test
    @DisplayName("Aborts push dispatch safely if Redis presence lookup fails")
    void sendForMessage_abortsWhenRedisPresenceFails() {
        UUID recipientId = UUID.randomUUID();
        Message msg = Message.builder().id(99L).conversation(groupConv).sender(sender)
                .messageType(MessageType.TEXT).body("Hi").deleted(false).build();
        PushTokenRepository.EligiblePushRecipient p = recipient(UUID.randomUUID(), recipientId, "tok-1", true);

        when(messageRepository.findWithConversationAndSenderById(99L)).thenReturn(Optional.of(msg));
        when(pushTokenRepository.findEligiblePushRecipients(
                eq(convId), eq(senderId), eq(99L), eq("GROUP"), any(), eq(new UUID(0L, 0L)), eq(500)))
                .thenReturn(List.of(p));
        when(presenceService.findOnlineUserIds(anyCollection()))
                .thenThrow(new RedisConnectionFailureException("Redis down"));

        assertDoesNotThrow(() -> notificationPushService.sendForMessage(99L));
        verifyNoInteractions(pushGateway);
    }

    private PushTokenRepository.EligiblePushRecipient recipient(
            UUID tokenId, UUID userId, String token, boolean previewEnabled
    ) {
        return new PushTokenRepository.EligiblePushRecipient() {
            @Override
            public UUID getTokenId() {
                return tokenId;
            }

            @Override
            public UUID getUserId() {
                return userId;
            }

            @Override
            public String getToken() {
                return token;
            }

            @Override
            public boolean getPreviewEnabled() {
                return previewEnabled;
            }
        };
    }
}
