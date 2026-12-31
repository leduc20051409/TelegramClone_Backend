package com.leanhduc.telegramclone.service.conversation.query;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record InboxSnapshot(
        List<InboxSummaryRow> summaries,
        Map<UUID, List<PrivateParticipantRow>> privateParticipantsByConversationId,
        Map<UUID, String> mediaUrlsById
) {
    public static InboxSnapshot empty() {
        return new InboxSnapshot(List.of(), Map.of(), Map.of());
    }
}
