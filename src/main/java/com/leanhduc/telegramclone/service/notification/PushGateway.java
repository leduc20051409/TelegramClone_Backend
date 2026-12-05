package com.leanhduc.telegramclone.service.notification;

import com.leanhduc.telegramclone.model.enums.ConversationType;

import java.util.List;
import java.util.UUID;

public interface PushGateway {

    record PushPayload(
            UUID conversationId,
            Long messageId,
            ConversationType conversationType,
            String title,
            String body,
            boolean previewEnabled
    ) {
    }

    record PushBatchResult(
            int successCount,
            List<String> invalidTokens,
            int retryableFailureCount
    ) {
    }

    /**
     * Dispatches a push notification batch.
     *
     * @param tokens             recipient device tokens (up to 500 per provider multicast call)
     * @param payload            notification content and privacy flag
     * @param singleTargetUserId non-null when all tokens in the batch belong to a single user
     *                           (e.g. PRIVATE chat), allowing targetUserId cross-checking in client SW
     */
    PushBatchResult sendMulticast(List<String> tokens, PushPayload payload, UUID singleTargetUserId);
}
