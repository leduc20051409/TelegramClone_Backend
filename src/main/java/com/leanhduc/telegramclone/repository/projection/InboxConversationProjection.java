package com.leanhduc.telegramclone.repository.projection;

import java.time.Instant;
import java.util.UUID;

public interface InboxConversationProjection {
    UUID getConversationId();
    String getType();
    String getTitle();
    String getDescription();
    UUID getAvatarMediaId();
    String getUsername();
    Boolean getIsPublic();
    UUID getLinkedDiscussionGroupId();
    Integer getSlowModeDelaySeconds();
    Instant getCreatedAt();
    Boolean getIsMuted();
    Instant getMutedUntil();
    String getLastMessageBody();
    Instant getLastMessageTimestamp();
    UUID getLastMessageSenderId();
}
