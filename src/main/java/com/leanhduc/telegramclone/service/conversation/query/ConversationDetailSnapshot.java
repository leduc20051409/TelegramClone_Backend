package com.leanhduc.telegramclone.service.conversation.query;

import com.leanhduc.telegramclone.dto.message.ChatMessageResponse;
import com.leanhduc.telegramclone.dto.user.UserDto;

import java.util.List;

public record ConversationDetailSnapshot(
        InboxSummaryRow summary,
        List<UserDto> participantsWithoutPresence,
        List<ChatMessageResponse> pinnedMessages,
        String conversationAvatarUrl
) {
}
