package com.leanhduc.telegramclone.service.conversation.query;

import com.leanhduc.telegramclone.dto.media.MediaAttachmentDto;
import com.leanhduc.telegramclone.dto.message.ChatMessageResponse;
import com.leanhduc.telegramclone.dto.user.UserDto;
import com.leanhduc.telegramclone.exception.BusinessException;
import com.leanhduc.telegramclone.exception.ErrorCode;
import com.leanhduc.telegramclone.mapper.MessageMapper;
import com.leanhduc.telegramclone.model.ConversationMember;
import com.leanhduc.telegramclone.model.Message;
import com.leanhduc.telegramclone.model.MessageMedia;
import com.leanhduc.telegramclone.model.MessagePostView;
import com.leanhduc.telegramclone.model.PinnedMessage;
import com.leanhduc.telegramclone.model.User;
import com.leanhduc.telegramclone.model.enums.ConversationType;
import com.leanhduc.telegramclone.model.enums.RoleUser;
import com.leanhduc.telegramclone.repository.ConversationMemberRepository;
import com.leanhduc.telegramclone.repository.ConversationRepository;
import com.leanhduc.telegramclone.repository.MediaRepository;
import com.leanhduc.telegramclone.repository.MessageMediaRepository;
import com.leanhduc.telegramclone.repository.MessagePostViewRepository;
import com.leanhduc.telegramclone.repository.MessageRepository;
import com.leanhduc.telegramclone.repository.PinnedMessageRepository;
import com.leanhduc.telegramclone.repository.projection.ConversationCountProjection;
import com.leanhduc.telegramclone.repository.projection.InboxConversationProjection;
import com.leanhduc.telegramclone.repository.projection.MediaUrlProjection;
import com.leanhduc.telegramclone.repository.projection.PrivateParticipantProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.inbox.read-store", havingValue = "live-sql", matchIfMissing = true)
public class LiveSqlInboxReadStore implements ConversationInboxReadStore {

    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final MessageRepository messageRepository;
    private final MediaRepository mediaRepository;
    private final PinnedMessageRepository pinnedMessageRepository;
    private final MessageMediaRepository messageMediaRepository;
    private final MessagePostViewRepository messagePostViewRepository;
    private final MessageMapper messageMapper;

    @Override
    @Transactional(readOnly = true)
    public InboxSnapshot loadInboxSnapshot(UUID userId) {
        List<InboxConversationProjection> projections = conversationRepository.findInboxSummariesByUserId(userId);
        if (projections.isEmpty()) {
            return InboxSnapshot.empty();
        }

        List<UUID> allConversationIds = new ArrayList<>(projections.size());
        List<UUID> privateConversationIds = new ArrayList<>();
        Set<UUID> avatarMediaIds = new HashSet<>();

        for (InboxConversationProjection projection : projections) {
            UUID conversationId = projection.getConversationId();
            allConversationIds.add(conversationId);
            if (ConversationType.PRIVATE.name().equalsIgnoreCase(projection.getType())) {
                privateConversationIds.add(conversationId);
            }
            if (projection.getAvatarMediaId() != null) {
                avatarMediaIds.add(projection.getAvatarMediaId());
            }
        }

        Map<UUID, Integer> memberCountsByConvId = toCountMap(
                memberRepository.countActiveMembersByConversationIds(allConversationIds)
        );
        Map<UUID, Integer> unreadCountsByConvId = toCountMap(
                messageRepository.countUnreadMessagesByConversationIds(userId, allConversationIds)
        );

        Map<UUID, List<PrivateParticipantRow>> privateParticipantsByConvId = new HashMap<>();
        if (!privateConversationIds.isEmpty()) {
            List<PrivateParticipantProjection> participantProjections =
                    memberRepository.findPrivateParticipantsByConversationIds(privateConversationIds);
            for (PrivateParticipantProjection participant : participantProjections) {
                if (participant.getAvatarMediaId() != null) {
                    avatarMediaIds.add(participant.getAvatarMediaId());
                }
                PrivateParticipantRow row = new PrivateParticipantRow(
                        participant.getConversationId(),
                        participant.getUserId(),
                        participant.getUsername(),
                        participant.getDisplayName(),
                        participant.getBio(),
                        participant.getAvatarMediaId(),
                        parseRoleUser(participant.getUserRole()),
                        participant.getGroupRole(),
                        participant.getLastSeen()
                );
                privateParticipantsByConvId
                        .computeIfAbsent(participant.getConversationId(), key -> new ArrayList<>())
                        .add(row);
            }
        }

        Map<UUID, String> mediaUrlsById = fetchMediaUrls(avatarMediaIds);
        Instant now = Instant.now();

        List<InboxSummaryRow> summaries = new ArrayList<>(projections.size());
        for (InboxConversationProjection projection : projections) {
            UUID conversationId = projection.getConversationId();
            summaries.add(toInboxSummaryRow(
                    projection,
                    unreadCountsByConvId.getOrDefault(conversationId, 0),
                    memberCountsByConvId.getOrDefault(conversationId, 0),
                    now
            ));
        }

        return new InboxSnapshot(summaries, privateParticipantsByConvId, mediaUrlsById);
    }

    @Override
    @Transactional(readOnly = true)
    public ConversationDetailSnapshot loadConversationDetailSnapshot(UUID userId, UUID conversationId) {
        InboxConversationProjection projection = conversationRepository
                .findInboxSummaryByUserIdAndConversationId(userId, conversationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONVERSATION_NOT_FOUND));

        boolean isMember = memberRepository.existsByConversationIdAndUserIdAndLeftAtIsNull(conversationId, userId);
        boolean isPublic = Boolean.TRUE.equals(projection.getIsPublic());
        if (!isMember && !isPublic) {
            throw new BusinessException(ErrorCode.NOT_IN_CONVERSATION);
        }

        List<ConversationMember> activeMembers = memberRepository.findActiveMembersWithUserByConversationId(conversationId);
        int unreadCount = 0;
        if (isMember) {
            Map<UUID, Integer> unreadMap = toCountMap(
                    messageRepository.countUnreadMessagesByConversationIds(userId, List.of(conversationId))
            );
            unreadCount = unreadMap.getOrDefault(conversationId, 0);
        }

        Set<UUID> avatarMediaIds = new HashSet<>();
        if (projection.getAvatarMediaId() != null) {
            avatarMediaIds.add(projection.getAvatarMediaId());
        }
        for (ConversationMember member : activeMembers) {
            User user = member.getUser();
            if (user != null && user.getAvatarMediaId() != null) {
                avatarMediaIds.add(user.getAvatarMediaId());
            }
        }
        Map<UUID, String> mediaUrlsById = fetchMediaUrls(avatarMediaIds);

        List<UserDto> participants = new ArrayList<>(activeMembers.size());
        for (ConversationMember member : activeMembers) {
            User user = member.getUser();
            if (user == null) {
                continue;
            }
            UserDto dto = new UserDto(
                    user.getId(),
                    user.getUsername(),
                    user.getDisplayName(),
                    null,
                    user.getBio(),
                    user.getAvatarMediaId(),
                    user.getRole(),
                    member.getRole() != null ? member.getRole().name() : null,
                    member.getMemberPermissions(),
                    member.getAdminPermissions()
            );
            dto.setAvatarUrl(user.getAvatarMediaId() != null ? mediaUrlsById.get(user.getAvatarMediaId()) : null);
            dto.setOnline(false);
            dto.setLastSeen(user.getLastSeen());
            participants.add(dto);
        }

        ConversationType conversationType = ConversationType.valueOf(projection.getType().toUpperCase());
        List<ChatMessageResponse> pinnedMessages = loadPinnedMessages(conversationId, conversationType == ConversationType.CHANNEL);

        InboxSummaryRow summary = toInboxSummaryRow(projection, unreadCount, activeMembers.size(), Instant.now());
        String conversationAvatarUrl = projection.getAvatarMediaId() != null
                ? mediaUrlsById.get(projection.getAvatarMediaId())
                : null;

        return new ConversationDetailSnapshot(summary, participants, pinnedMessages, conversationAvatarUrl);
    }

    private List<ChatMessageResponse> loadPinnedMessages(UUID conversationId, boolean isChannel) {
        List<PinnedMessage> pinned = pinnedMessageRepository.findAllByConversationIdWithMessageOrderByPinnedAtDesc(conversationId);
        if (pinned.isEmpty()) {
            return List.of();
        }

        List<Message> messages = pinned.stream()
                .map(PinnedMessage::getMessage)
                .toList();
        List<Long> messageIds = messages.stream()
                .map(Message::getId)
                .toList();

        List<MessageMedia> messageMediaList = messageMediaRepository.findByMessageIdInWithMedia(messageIds);
        Map<Long, List<MessageMedia>> mediaByMessageId = new HashMap<>();
        for (MessageMedia messageMedia : messageMediaList) {
            mediaByMessageId
                    .computeIfAbsent(messageMedia.getMessage().getId(), key -> new ArrayList<>())
                    .add(messageMedia);
        }

        Map<Long, Long> viewCountByMessageId = Collections.emptyMap();
        if (isChannel) {
            viewCountByMessageId = messagePostViewRepository.findAllById(messageIds).stream()
                    .collect(Collectors.toMap(MessagePostView::getMessageId, MessagePostView::getViewCount));
        }

        List<ChatMessageResponse> responses = new ArrayList<>(messages.size());
        for (Message message : messages) {
            List<MessageMedia> attachments = mediaByMessageId.getOrDefault(message.getId(), List.of());
            List<MediaAttachmentDto> mediaDtos = attachments.stream()
                    .map(MessageMedia::getMedia)
                    .map(m -> new MediaAttachmentDto(
                            m.getId(),
                            m.getUrl(),
                            m.getMimeType(),
                            m.getFileName(),
                            m.getFileSize() == null ? 0L : m.getFileSize(),
                            m.getResourceType(),
                            m.getWidth(),
                            m.getHeight(),
                            m.getDurationSeconds()
                    ))
                    .toList();
            Long viewCount = isChannel ? viewCountByMessageId.getOrDefault(message.getId(), 0L) : null;
            responses.add(messageMapper.toResponse(message, mediaDtos, viewCount));
        }
        return responses;
    }

    private InboxSummaryRow toInboxSummaryRow(
            InboxConversationProjection projection,
            int unreadCount,
            int memberCount,
            Instant now
    ) {
        Instant mutedUntil = projection.getMutedUntil();
        boolean effectiveMuted = mutedUntil != null
                ? mutedUntil.isAfter(now)
                : Boolean.TRUE.equals(projection.getIsMuted());
        Instant effectiveMutedUntil = effectiveMuted ? mutedUntil : null;

        return new InboxSummaryRow(
                projection.getConversationId(),
                ConversationType.valueOf(projection.getType().toUpperCase()),
                projection.getTitle(),
                projection.getDescription(),
                projection.getAvatarMediaId(),
                projection.getUsername(),
                Boolean.TRUE.equals(projection.getIsPublic()),
                projection.getLinkedDiscussionGroupId(),
                projection.getSlowModeDelaySeconds() != null ? projection.getSlowModeDelaySeconds() : 0,
                projection.getCreatedAt(),
                effectiveMuted,
                effectiveMutedUntil,
                projection.getLastMessageBody(),
                projection.getLastMessageTimestamp(),
                projection.getLastMessageSenderId(),
                unreadCount,
                memberCount
        );
    }

    private Map<UUID, Integer> toCountMap(List<ConversationCountProjection> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, Integer> result = new HashMap<>(rows.size());
        for (ConversationCountProjection row : rows) {
            result.put(row.getConversationId(), row.getCountValue() != null ? row.getCountValue().intValue() : 0);
        }
        return result;
    }

    private Map<UUID, String> fetchMediaUrls(Collection<UUID> mediaIds) {
        if (mediaIds == null || mediaIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<MediaUrlProjection> rows = mediaRepository.findUrlsByIdIn(mediaIds);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, String> urlMap = new HashMap<>(rows.size());
        for (MediaUrlProjection row : rows) {
            if (row.getUrl() != null) {
                urlMap.put(row.getId(), row.getUrl());
            }
        }
        return urlMap;
    }

    private RoleUser parseRoleUser(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            return RoleUser.USER;
        }
        try {
            return RoleUser.valueOf(rawRole.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return RoleUser.USER;
        }
    }
}
