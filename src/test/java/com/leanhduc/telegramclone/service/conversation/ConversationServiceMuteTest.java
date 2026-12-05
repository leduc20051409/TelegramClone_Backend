package com.leanhduc.telegramclone.service.conversation;

import com.leanhduc.telegramclone.dto.conversation.UpdateMuteRequest;
import com.leanhduc.telegramclone.dto.notification.ConversationMuteResponse;
import com.leanhduc.telegramclone.event.ConversationMuteUpdatedEvent;
import com.leanhduc.telegramclone.exception.BusinessException;
import com.leanhduc.telegramclone.exception.ErrorCode;
import com.leanhduc.telegramclone.mapper.ConversationMapper;
import com.leanhduc.telegramclone.mapper.MessageMapper;
import com.leanhduc.telegramclone.model.*;
import com.leanhduc.telegramclone.model.enums.ConversationRole;
import com.leanhduc.telegramclone.model.enums.ConversationType;
import com.leanhduc.telegramclone.repository.*;
import com.leanhduc.telegramclone.service.Presence.IPresenceService;
import com.leanhduc.telegramclone.service.invite.IConversationInviteLinkService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ConversationServiceMuteTest {

    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private ConversationMemberRepository memberRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MessageRepository messageRepository;
    @Mock
    private MediaRepository mediaRepository;
    @Mock
    private UnreadCounterRepository unreadCounterRepository;
    @Mock
    private ConversationMapper conversationMapper;
    @Mock
    private PinnedMessageRepository pinnedMessageRepository;
    @Mock
    private MessageMapper messageMapper;
    @Mock
    private MessageMediaRepository messageMediaRepository;
    @Mock
    private MessagePostViewRepository messagePostViewRepository;
    @Mock
    private IPresenceService presenceService;
    @Mock
    private IConversationInviteLinkService inviteLinkService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private IPermissionService permissionService;
    @Mock
    private RedisTemplate<String, String> redisTemplate;
    @Mock
    private ContactRepository contactRepository;

    @InjectMocks
    private ConversationService conversationService;

    private UUID conversationId;
    private UUID userId;
    private UUID partnerId;
    private Conversation privateConv;
    private ConversationMember member;
    private ConversationMember partnerMember;

    @BeforeEach
    void setUp() {
        conversationId = UUID.randomUUID();
        userId = UUID.randomUUID();
        partnerId = UUID.randomUUID();

        privateConv = Conversation.builder()
                .id(conversationId)
                .type(ConversationType.PRIVATE)
                .build();

        member = ConversationMember.builder()
                .id(new ConversationMemberId(conversationId, userId))
                .conversation(privateConv)
                .user(User.builder().id(userId).username("alice").build())
                .role(ConversationRole.MEMBER)
                .build();

        partnerMember = ConversationMember.builder()
                .id(new ConversationMemberId(conversationId, partnerId))
                .conversation(privateConv)
                .user(User.builder().id(partnerId).username("bob").build())
                .role(ConversationRole.MEMBER)
                .build();
    }

    @Test
    @DisplayName("Mutes conversation for durationSeconds, syncs Contact, and publishes ConversationMuteUpdatedEvent")
    void updateMemberMute_timedDurationSyncsContactAndPublishesEvent() {
        Contact contact = Contact.builder()
                .id(new ContactId(userId, partnerId))
                .muted(false)
                .build();

        when(conversationRepository.findById(conversationId)).thenReturn(Optional.of(privateConv));
        when(memberRepository.findById(new ConversationMemberId(conversationId, userId))).thenReturn(Optional.of(member));
        when(memberRepository.findByConversationIdAndLeftAtIsNull(conversationId)).thenReturn(List.of(member, partnerMember));
        when(contactRepository.findByIdOwnerIdAndIdContactId(userId, partnerId)).thenReturn(Optional.of(contact));

        ConversationMuteResponse response = conversationService.updateMemberMute(
                userId, conversationId, new UpdateMuteRequest(null, 3600L, null)
        );

        assertTrue(response.isMuted());
        assertNotNull(response.mutedUntil());
        assertTrue(response.mutedUntil().isAfter(Instant.now().plusSeconds(3500)));
        assertTrue(member.isMuted());
        assertTrue(contact.isMuted());
        verify(memberRepository).save(member);
        verify(contactRepository).save(contact);
        verify(eventPublisher).publishEvent(any(ConversationMuteUpdatedEvent.class));
    }

    @Test
    @DisplayName("Permanent mute (-1) sets sentinel mutedUntil and unmute (0) clears it")
    void updateMemberMute_permanentAndUnmute() {
        when(conversationRepository.findById(conversationId)).thenReturn(Optional.of(privateConv));
        when(memberRepository.findById(new ConversationMemberId(conversationId, userId))).thenReturn(Optional.of(member));
        when(memberRepository.findByConversationIdAndLeftAtIsNull(conversationId)).thenReturn(List.of(member, partnerMember));
        when(contactRepository.findByIdOwnerIdAndIdContactId(userId, partnerId)).thenReturn(Optional.empty());

        ConversationMuteResponse perm = conversationService.updateMemberMute(
                userId, conversationId, new UpdateMuteRequest(null, -1L, null)
        );
        assertTrue(perm.isMuted());
        assertEquals(ConversationMember.PERMANENT_MUTE_UNTIL, perm.mutedUntil());

        ConversationMuteResponse unmuted = conversationService.updateMemberMute(
                userId, conversationId, new UpdateMuteRequest(null, 0L, null)
        );
        assertFalse(unmuted.isMuted());
        assertNull(unmuted.mutedUntil());
    }

    @Test
    @DisplayName("Lazy evaluation treats expired mutedUntil as unmuted without needing cron cleanup")
    void isCurrentlyMuted_lazyExpiry() {
        member.setMuted(true);
        member.setMutedUntil(Instant.now().minusSeconds(60));
        assertFalse(member.isCurrentlyMuted(Instant.now()));

        member.setMutedUntil(Instant.now().plusSeconds(60));
        assertTrue(member.isCurrentlyMuted(Instant.now()));
    }

    @Test
    @DisplayName("Rejects invalid negative duration other than -1")
    void updateMemberMute_invalidDurationThrows() {
        when(conversationRepository.findById(conversationId)).thenReturn(Optional.of(privateConv));
        when(memberRepository.findById(new ConversationMemberId(conversationId, userId))).thenReturn(Optional.of(member));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> conversationService.updateMemberMute(userId, conversationId, new UpdateMuteRequest(null, -5L, null)));
        assertEquals(ErrorCode.INVALID_MUTE_DURATION, ex.getErrorCode());
    }
}
