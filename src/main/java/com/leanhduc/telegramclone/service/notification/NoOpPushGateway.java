package com.leanhduc.telegramclone.service.notification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.notification.fcm.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpPushGateway implements PushGateway {

    @Override
    public PushBatchResult sendMulticast(List<String> tokens, PushPayload payload, UUID singleTargetUserId) {
        if (tokens == null || tokens.isEmpty() || payload == null) {
            return new PushBatchResult(0, List.of(), 0);
        }
        log.debug("FCM disabled (NoOpPushGateway): skipped push for conversationId={}, messageId={}, tokens={}, previewEnabled={}",
                payload.conversationId(), payload.messageId(), tokens.size(), payload.previewEnabled());
        return new PushBatchResult(tokens.size(), List.of(), 0);
    }
}
