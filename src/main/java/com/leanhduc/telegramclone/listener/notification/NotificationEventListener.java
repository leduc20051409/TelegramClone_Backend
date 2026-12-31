package com.leanhduc.telegramclone.listener.notification;

import com.leanhduc.telegramclone.dto.websocket.WsEnvelope;
import com.leanhduc.telegramclone.event.ConversationMuteUpdatedEvent;
import com.leanhduc.telegramclone.event.MessageCreatedEvent;
import com.leanhduc.telegramclone.event.MessagesForwardedEvent;
import com.leanhduc.telegramclone.event.NotificationSettingsUpdatedEvent;
import com.leanhduc.telegramclone.model.enums.WsEventType;
import com.leanhduc.telegramclone.service.broadcast.ChatBroadcaster;
import com.leanhduc.telegramclone.service.notification.NotificationPushService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationPushService notificationPushService;
    private final ChatBroadcaster chatBroadcaster;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = false)
    public void handleMessageCreated(MessageCreatedEvent event) {
        if (event == null || event.message() == null) {
            return;
        }
        notificationPushService.sendForMessage(event.message().id());
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = false)
    public void handleMessagesForwarded(MessagesForwardedEvent event) {
        if (event == null || event.broadcasts() == null) {
            return;
        }
        for (MessagesForwardedEvent.TargetBroadcastDto broadcast : event.broadcasts()) {
            if (broadcast.messageResponse() != null) {
                notificationPushService.sendForMessage(broadcast.messageResponse().id());
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = false)
    public void handleNotificationSettingsUpdated(NotificationSettingsUpdatedEvent event) {
        if (event == null || event.userId() == null || event.settings() == null) {
            return;
        }
        chatBroadcaster.sendToUser(
                event.userId(),
                WsEnvelope.of(WsEventType.NOTIFICATION_SETTINGS_UPDATED, event.settings())
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = false)
    public void handleConversationMuteUpdated(ConversationMuteUpdatedEvent event) {
        if (event == null || event.userId() == null || event.payload() == null) {
            return;
        }
        chatBroadcaster.sendToUser(
                event.userId(),
                WsEnvelope.of(WsEventType.CONVERSATION_MUTE_UPDATED, event.payload())
        );
    }
}
