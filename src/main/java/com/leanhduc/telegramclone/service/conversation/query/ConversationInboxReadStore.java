package com.leanhduc.telegramclone.service.conversation.query;

import java.util.UUID;

/**
 * Read-side port abstracting the inbox/conversation query storage engine.
 * <p>
 * Current implementation: {@link LiveSqlInboxReadStore} (Option 2 — batched live SQL).
 * Future upgrade path: add a {@code ProjectedInboxReadStore} reading denormalized
 * {@code conversations.last_seq / last_message_*} or {@code conversation_list}
 * and switch {@code app.inbox.read-store=projected} with no upstream changes.
 */
public interface ConversationInboxReadStore {

    InboxSnapshot loadInboxSnapshot(UUID userId);

    ConversationDetailSnapshot loadConversationDetailSnapshot(UUID userId, UUID conversationId);
}
