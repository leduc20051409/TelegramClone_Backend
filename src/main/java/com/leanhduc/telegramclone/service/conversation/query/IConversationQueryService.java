package com.leanhduc.telegramclone.service.conversation.query;

import com.leanhduc.telegramclone.dto.conversation.ConversationResponse;

import java.util.List;
import java.util.UUID;

public interface IConversationQueryService {

    /**
     * Loads lightweight inbox summaries for the authenticated user.
     * For GROUP/CHANNEL conversations, participants and pinnedMessages are intentionally empty;
     * memberCount is populated for display.
     */
    List<ConversationResponse> getInboxSummaries(UUID userId);

    /**
     * Loads full conversation detail including active participants (with online presence)
     * and pinned messages for a single conversation.
     */
    ConversationResponse getConversationDetail(UUID userId, UUID conversationId);
}
