package com.leanhduc.telegramclone.dto.conversation;

import java.time.Instant;

public record UpdateMuteRequest(
        Boolean isMuted,
        Long durationSeconds,
        Instant mutedUntil
) {
}
