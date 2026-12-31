package com.leanhduc.telegramclone.service.notification;

import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import com.google.firebase.messaging.WebpushConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBean(FirebaseMessaging.class)
public class FcmPushGateway implements PushGateway {

    private static final int FCM_MAX_BATCH_SIZE = 500;
    private static final int MAX_TITLE_LENGTH = 80;
    private static final int MAX_PREVIEW_BODY_LENGTH = 100;
    private static final String HIDDEN_PREVIEW_BODY = "You have a new message";

    private final FirebaseMessaging firebaseMessaging;

    @Override
    public PushBatchResult sendMulticast(List<String> tokens, PushPayload payload, UUID singleTargetUserId) {
        if (tokens == null || tokens.isEmpty() || payload == null) {
            return new PushBatchResult(0, List.of(), 0);
        }

        int totalSuccess = 0;
        int totalRetryable = 0;
        List<String> invalidTokens = new ArrayList<>();

        Map<String, String> dataPayload = buildDataPayload(payload, singleTargetUserId);
        String collapseKey = payload.conversationId().toString();

        for (int start = 0; start < tokens.size(); start += FCM_MAX_BATCH_SIZE) {
            int end = Math.min(tokens.size(), start + FCM_MAX_BATCH_SIZE);
            List<String> chunk = tokens.subList(start, end);

            MulticastMessage message = MulticastMessage.builder()
                    .addAllTokens(chunk)
                    .putAllData(dataPayload)
                    .setWebpushConfig(WebpushConfig.builder()
                            .putHeader("TTL", "86400")
                            .putHeader("Topic", collapseKey)
                            .build())
                    .setAndroidConfig(AndroidConfig.builder()
                            .setCollapseKey(collapseKey)
                            .build())
                    .build();

            try {
                BatchResponse response = firebaseMessaging.sendEachForMulticast(message);
                List<SendResponse> responses = response.getResponses();
                for (int i = 0; i < responses.size(); i++) {
                    SendResponse sendResponse = responses.get(i);
                    if (sendResponse.isSuccessful()) {
                        totalSuccess++;
                    } else {
                        FirebaseMessagingException ex = sendResponse.getException();
                        MessagingErrorCode errorCode = ex != null ? ex.getMessagingErrorCode() : null;
                        if (errorCode == MessagingErrorCode.UNREGISTERED
                                || errorCode == MessagingErrorCode.INVALID_ARGUMENT) {
                            invalidTokens.add(chunk.get(i));
                        } else {
                            totalRetryable++;
                        }
                    }
                }
            } catch (FirebaseMessagingException ex) {
                log.warn("FCM multicast failed for conversationId={} chunkSize={}: {}",
                        payload.conversationId(), chunk.size(), ex.getMessage());
                totalRetryable += chunk.size();
            }
        }

        return new PushBatchResult(totalSuccess, invalidTokens, totalRetryable);
    }

    private Map<String, String> buildDataPayload(PushPayload payload, UUID singleTargetUserId) {
        Map<String, String> data = new HashMap<>();
        data.put("conversationId", payload.conversationId().toString());
        data.put("messageId", String.valueOf(payload.messageId()));
        data.put("conversationType", payload.conversationType().name());
        data.put("title", truncate(payload.title(), MAX_TITLE_LENGTH, "New message"));
        data.put("body", payload.previewEnabled()
                ? truncate(payload.body(), MAX_PREVIEW_BODY_LENGTH, HIDDEN_PREVIEW_BODY)
                : HIDDEN_PREVIEW_BODY);
        data.put("showPreview", String.valueOf(payload.previewEnabled()));
        data.put("tag", payload.conversationId().toString());
        if (singleTargetUserId != null) {
            data.put("targetUserId", singleTargetUserId.toString());
        }
        return data;
    }

    private String truncate(String value, int maxLength, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }
        return trimmed.substring(0, maxLength - 3) + "...";
    }
}
