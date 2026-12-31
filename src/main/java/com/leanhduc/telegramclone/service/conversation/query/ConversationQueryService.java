package com.leanhduc.telegramclone.service.conversation.query;

import com.leanhduc.telegramclone.dto.conversation.ConversationResponse;
import com.leanhduc.telegramclone.dto.user.UserDto;
import com.leanhduc.telegramclone.model.enums.ConversationType;
import com.leanhduc.telegramclone.service.Presence.IPresenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pragmatic CQRS 3-phase query assembler for conversations.
 * <p>
 * Intentionally NOT annotated with {@code @Transactional}:
 * Phase 1 (DB read via {@link ConversationInboxReadStore}) opens and closes a short read-only
 * transaction before Phase 2 invokes Redis pipelined presence lookups, preventing HikariCP
 * connection starvation during external network I/O.
 */
@Service
@RequiredArgsConstructor
public class ConversationQueryService implements IConversationQueryService {

    private static final int PRESENCE_BATCH_SIZE = 1000;

    private final ConversationInboxReadStore inboxReadStore;
    private final IPresenceService presenceService;

    @Override
    public List<ConversationResponse> getInboxSummaries(UUID userId) {
        // Phase 1: Short read-only DB transaction (returns detached snapshots)
        InboxSnapshot snapshot = inboxReadStore.loadInboxSnapshot(userId);
        if (snapshot.summaries().isEmpty()) {
            return List.of();
        }

        // Phase 2: External Redis Pipeline outside DB transaction
        Set<UUID> presenceUserIds = new HashSet<>();
        for (List<PrivateParticipantRow> participants : snapshot.privateParticipantsByConversationId().values()) {
            for (PrivateParticipantRow participant : participants) {
                presenceUserIds.add(participant.userId());
            }
        }
        Set<UUID> onlineUserIds = fetchOnlineUserIdsChunked(presenceUserIds);

        // Phase 3: Pure in-memory assembly
        Map<UUID, String> mediaUrlsById = snapshot.mediaUrlsById();
        List<ConversationResponse> responses = new ArrayList<>(snapshot.summaries().size());

        for (InboxSummaryRow row : snapshot.summaries()) {
            UUID conversationId = row.conversationId();
            UUID partnerId = null;
            List<UserDto> participants = List.of();

            if (row.type() == ConversationType.PRIVATE) {
                List<PrivateParticipantRow> rawParticipants = snapshot.privateParticipantsByConversationId()
                        .getOrDefault(conversationId, List.of());
                participants = new ArrayList<>(rawParticipants.size());
                for (PrivateParticipantRow p : rawParticipants) {
                    if (partnerId == null && !p.userId().equals(userId)) {
                        partnerId = p.userId();
                    }
                    UserDto dto = new UserDto(
                            p.userId(),
                            p.username(),
                            p.displayName(),
                            null,
                            p.bio(),
                            p.avatarMediaId(),
                            p.userRole(),
                            p.groupRole()
                    );
                    dto.setAvatarUrl(p.avatarMediaId() != null ? mediaUrlsById.get(p.avatarMediaId()) : null);
                    dto.setOnline(onlineUserIds.contains(p.userId()));
                    dto.setLastSeen(p.lastSeen());
                    participants.add(dto);
                }
            }

            String conversationAvatarUrl = row.avatarMediaId() != null
                    ? mediaUrlsById.get(row.avatarMediaId())
                    : null;

            responses.add(new ConversationResponse(
                    conversationId,
                    row.type(),
                    row.title(),
                    row.createdAt(),
                    row.lastMessageBody(),
                    row.lastMessageTimestamp(),
                    partnerId,
                    conversationAvatarUrl,
                    row.avatarMediaId(),
                    row.description(),
                    participants,
                    row.lastMessageSenderId(),
                    row.unreadCount(),
                    List.of(),
                    row.username(),
                    row.isPublic(),
                    row.linkedDiscussionGroupId(),
                    row.slowModeDelaySeconds(),
                    row.isMuted(),
                    row.mutedUntil(),
                    row.memberCount()
            ));
        }

        return responses;
    }

    @Override
    public ConversationResponse getConversationDetail(UUID userId, UUID conversationId) {
        // Phase 1: Short read-only DB transaction (membership check + members + pinned messages)
        ConversationDetailSnapshot snapshot = inboxReadStore.loadConversationDetailSnapshot(userId, conversationId);

        // Phase 2: External Redis Pipeline outside DB transaction
        List<UserDto> participants = snapshot.participantsWithoutPresence();
        List<UUID> memberIds = new ArrayList<>(participants.size());
        for (UserDto participant : participants) {
            if (participant.getId() != null) {
                memberIds.add(participant.getId());
            }
        }
        Set<UUID> onlineUserIds = fetchOnlineUserIdsChunked(memberIds);

        // Phase 3: Pure in-memory assembly
        InboxSummaryRow row = snapshot.summary();
        UUID partnerId = null;
        for (UserDto participant : participants) {
            if (participant.getId() != null) {
                participant.setOnline(onlineUserIds.contains(participant.getId()));
                if (row.type() == ConversationType.PRIVATE && partnerId == null && !participant.getId().equals(userId)) {
                    partnerId = participant.getId();
                }
            }
        }

        return new ConversationResponse(
                row.conversationId(),
                row.type(),
                row.title(),
                row.createdAt(),
                row.lastMessageBody(),
                row.lastMessageTimestamp(),
                partnerId,
                snapshot.conversationAvatarUrl(),
                row.avatarMediaId(),
                row.description(),
                participants,
                row.lastMessageSenderId(),
                row.unreadCount(),
                snapshot.pinnedMessages(),
                row.username(),
                row.isPublic(),
                row.linkedDiscussionGroupId(),
                row.slowModeDelaySeconds(),
                row.isMuted(),
                row.mutedUntil(),
                row.memberCount()
        );
    }

    private Set<UUID> fetchOnlineUserIdsChunked(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptySet();
        }
        if (userIds.size() <= PRESENCE_BATCH_SIZE) {
            Set<UUID> online = presenceService.findOnlineUserIds(userIds);
            return online != null ? online : Collections.emptySet();
        }

        List<UUID> idList = new ArrayList<>(userIds);
        Set<UUID> onlineIds = new HashSet<>();
        for (int start = 0; start < idList.size(); start += PRESENCE_BATCH_SIZE) {
            int end = Math.min(start + PRESENCE_BATCH_SIZE, idList.size());
            Set<UUID> batchOnline = presenceService.findOnlineUserIds(idList.subList(start, end));
            if (batchOnline != null && !batchOnline.isEmpty()) {
                onlineIds.addAll(batchOnline);
            }
        }
        return onlineIds;
    }
}
