package com.leanhduc.telegramclone.repository.projection;

import java.time.Instant;
import java.util.UUID;

public interface PrivateParticipantProjection {
    UUID getConversationId();
    UUID getUserId();
    String getUsername();
    String getDisplayName();
    String getBio();
    UUID getAvatarMediaId();
    String getUserRole();
    String getGroupRole();
    Instant getLastSeen();
}
