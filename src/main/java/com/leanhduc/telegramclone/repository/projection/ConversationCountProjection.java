package com.leanhduc.telegramclone.repository.projection;

import java.util.UUID;

public interface ConversationCountProjection {
    UUID getConversationId();
    Long getCountValue();
}
