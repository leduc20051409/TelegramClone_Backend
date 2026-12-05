package com.leanhduc.telegramclone.service.notification;

import com.leanhduc.telegramclone.model.Conversation;
import com.leanhduc.telegramclone.model.Message;
import com.leanhduc.telegramclone.model.User;
import com.leanhduc.telegramclone.model.enums.ConversationType;
import com.leanhduc.telegramclone.model.enums.MessageType;
import com.leanhduc.telegramclone.repository.MessageRepository;
import com.leanhduc.telegramclone.repository.PushTokenRepository;
import com.leanhduc.telegramclone.service.Presence.IPresenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationPushService {

    static final String COLLAPSE_KEY_PREFIX = "notif:collapse:";
    private static final UUID ZERO_UUID = new UUID(0L, 0L);
    private static final int MAX_FCM_BATCH_SIZE = 500;

    private final MessageRepository messageRepository;
    private final PushTokenRepository pushTokenRepository;
    private final IPresenceService presenceService;
    private final RedisTemplate<String, String> redisTemplate;
    private final PushGateway pushGateway;
    private final INotificationService notificationService;

    @Value("${app.notification.collapse-ttl-seconds:10}")
    private long collapseTtlSeconds = 10;

    @Value("${app.notification.batch-size:500}")
    private int batchSize = 500;

    // Intentionally NOT @Transactional so DB connections are never held across Redis/FCM network I/O.
    public void sendForMessage(Long messageId) {
        if (messageId == null) {
            return;
        }

        Optional<Message> messageOpt = messageRepository.findWithConversationAndSenderById(messageId);
        if (messageOpt.isEmpty()) {
            return;
        }

        Message message = messageOpt.get();
        if (message.isDeleted() || message.getMessageType() == MessageType.SYSTEM) {
            return;
        }

        Conversation conversation = message.getConversation();
        ConversationType type = conversation.getType();
        User sender = message.getSender();
        UUID effectiveSenderId = sender != null ? sender.getId() : ZERO_UUID;

        String title = resolveTitle(conversation, type, sender);
        String previewBody = resolvePreviewBody(message, type, sender);

        int effectiveBatchSize = Math.max(1, Math.min(MAX_FCM_BATCH_SIZE, batchSize));
        UUID afterTokenId = ZERO_UUID;
        Map<UUID, Boolean> collapseDecisionByUser = new HashMap<>();

        while (true) {
            List<PushTokenRepository.EligiblePushRecipient> batch = pushTokenRepository.findEligiblePushRecipients(
                    conversation.getId(),
                    effectiveSenderId,
                    messageId,
                    type.name(),
                    Instant.now(),
                    afterTokenId,
                    effectiveBatchSize
            );
            if (batch.isEmpty()) {
                break;
            }

            afterTokenId = batch.get(batch.size() - 1).getTokenId();

            Set<UUID> batchUserIds = new HashSet<>();
            for (PushTokenRepository.EligiblePushRecipient candidate : batch) {
                batchUserIds.add(candidate.getUserId());
            }

            Set<UUID> onlineUserIds;
            try {
                onlineUserIds = presenceService.findOnlineUserIds(batchUserIds);
            } catch (Exception ex) {
                log.warn("Redis presence lookup failed; aborting push dispatch for messageId={}: {}",
                        messageId, ex.getMessage());
                break;
            }

            List<String> previewTokens = new ArrayList<>();
            Set<UUID> previewUsers = new HashSet<>();
            List<String> hiddenPreviewTokens = new ArrayList<>();
            Set<UUID> hiddenPreviewUsers = new HashSet<>();

            for (PushTokenRepository.EligiblePushRecipient candidate : batch) {
                UUID recipientUserId = candidate.getUserId();
                if (onlineUserIds.contains(recipientUserId)) {
                    continue;
                }

                // Memoize collapse per user within this message so multi-device tokens all receive the push.
                boolean allowed = collapseDecisionByUser.computeIfAbsent(
                        recipientUserId,
                        id -> tryAcquireCollapseLock(id, conversation.getId())
                );
                if (!allowed) {
                    continue;
                }

                if (candidate.getPreviewEnabled()) {
                    previewTokens.add(candidate.getToken());
                    previewUsers.add(recipientUserId);
                } else {
                    hiddenPreviewTokens.add(candidate.getToken());
                    hiddenPreviewUsers.add(recipientUserId);
                }
            }

            List<String> invalidTokens = new ArrayList<>();
            dispatchGroup(previewTokens, previewUsers, conversation.getId(), messageId, type, title, previewBody, true, invalidTokens);
            dispatchGroup(hiddenPreviewTokens, hiddenPreviewUsers, conversation.getId(), messageId, type, title, previewBody, false, invalidTokens);

            if (!invalidTokens.isEmpty()) {
                int deleted = notificationService.deleteInvalidTokens(invalidTokens);
                log.info("Removed {} invalid FCM tokens for conversationId={}", deleted, conversation.getId());
            }

            if (batch.size() < effectiveBatchSize) {
                break;
            }
        }
    }

    private boolean tryAcquireCollapseLock(UUID userId, UUID conversationId) {
        String key = COLLAPSE_KEY_PREFIX + userId + ":" + conversationId;
        Duration ttl = Duration.ofSeconds(Math.max(1L, collapseTtlSeconds));
        try {
            return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(key, "1", ttl));
        } catch (Exception ex) {
            log.warn("Redis collapse lock failed for userId={} conversationId={}: {}",
                    userId, conversationId, ex.getMessage());
            return false;
        }
    }

    private void dispatchGroup(
            List<String> tokens,
            Set<UUID> distinctUsers,
            UUID conversationId,
            Long messageId,
            ConversationType type,
            String title,
            String previewBody,
            boolean previewEnabled,
            List<String> invalidTokensOut
    ) {
        if (tokens.isEmpty()) {
            return;
        }
        UUID singleTargetUserId = distinctUsers.size() == 1 ? distinctUsers.iterator().next() : null;
        PushGateway.PushPayload payload = new PushGateway.PushPayload(
                conversationId, messageId, type, title, previewBody, previewEnabled
        );
        PushGateway.PushBatchResult result = pushGateway.sendMulticast(tokens, payload, singleTargetUserId);
        if (result.invalidTokens() != null && !result.invalidTokens().isEmpty()) {
            invalidTokensOut.addAll(result.invalidTokens());
        }
        if (result.retryableFailureCount() > 0) {
            log.warn("FCM partial failures for messageId={}, conversationId={}, success={}, retryable={}",
                    messageId, conversationId, result.successCount(), result.retryableFailureCount());
        }
    }

    private String resolveTitle(Conversation conversation, ConversationType type, User sender) {
        if (type == ConversationType.PRIVATE) {
            String senderName = resolveSenderName(sender);
            return senderName != null ? senderName : "New message";
        }
        String convTitle = conversation.getTitle();
        if (convTitle != null && !convTitle.isBlank()) {
            return convTitle.trim();
        }
        return type == ConversationType.CHANNEL ? "Channel" : "Group";
    }

    private String resolvePreviewBody(Message message, ConversationType type, User sender) {
        String rawBody = resolveMessageBody(message);
        if (type == ConversationType.GROUP) {
            String senderName = resolveSenderName(sender);
            if (senderName != null) {
                return senderName + ": " + rawBody;
            }
        }
        return rawBody;
    }

    private String resolveSenderName(User sender) {
        if (sender == null) {
            return null;
        }
        if (sender.getDisplayName() != null && !sender.getDisplayName().isBlank()) {
            return sender.getDisplayName().trim();
        }
        if (sender.getUsername() != null && !sender.getUsername().isBlank()) {
            return sender.getUsername().trim();
        }
        return null;
    }

    private String resolveMessageBody(Message message) {
        if (message.getBody() != null && !message.getBody().isBlank()) {
            return message.getBody().trim();
        }
        return switch (message.getMessageType()) {
            case IMAGE -> "[Photo]";
            case VIDEO -> "[Video]";
            case FILE -> "[File]";
            case TEXT, SYSTEM -> "New message";
        };
    }
}
