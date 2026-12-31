package com.leanhduc.telegramclone.security;

import com.leanhduc.telegramclone.model.Conversation;
import com.leanhduc.telegramclone.model.enums.ConversationType;
import com.leanhduc.telegramclone.repository.ConversationMemberRepository;
import com.leanhduc.telegramclone.repository.ConversationRepository;
import com.leanhduc.telegramclone.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final String USER_CHAT_QUEUE = "/user/queue/chat";
    private static final String CHANNEL_TOPIC_PREFIX = "/topic/channels/";

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository conversationMemberRepository;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command)) {
            return handleConnect(message, accessor);
        }
        if (StompCommand.SUBSCRIBE.equals(command)) {
            handleSubscribe(accessor);
        } else if (StompCommand.SEND.equals(command)) {
            handleSend(accessor);
        }
        return message;
    }

    private Message<?> handleConnect(Message<?> message, StompHeaderAccessor accessor) {
        String authorizationHeader = accessor.getFirstNativeHeader("Authorization");
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            log.warn("Missing Authorization header in WebSocket CONNECT");
            throw new IllegalArgumentException("Missing Authorization header");
        }

        String token = authorizationHeader.substring(7);
        if (!jwtTokenProvider.validateToken(token)) {
            log.warn("Invalid JWT token in WebSocket CONNECT");
            throw new IllegalArgumentException("Invalid JWT token in WebSocket connect");
        }

        UUID userId = jwtTokenProvider.getUserIdFromToken(token);
        String authorities = jwtTokenProvider.getAuthorities(token);

        List<GrantedAuthority> auth = AuthorityUtils.commaSeparatedStringToAuthorityList(authorities);
        Authentication authentication = new UsernamePasswordAuthenticationToken(userId.toString(), null, auth);
        accessor.setUser(authentication);
        return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
    }

    private void handleSubscribe(StompHeaderAccessor accessor) {
        UUID userId = extractAuthenticatedUserId(accessor, "Unauthenticated WebSocket SUBSCRIBE");
        String destination = accessor.getDestination();
        if (destination == null || destination.isBlank()) {
            throw new IllegalArgumentException("Missing WebSocket subscription destination");
        }

        if (USER_CHAT_QUEUE.equals(destination)) {
            return;
        }

        if (destination.startsWith(CHANNEL_TOPIC_PREFIX)) {
            String rawChannelId = destination.substring(CHANNEL_TOPIC_PREFIX.length());
            if (!rawChannelId.isBlank() && !rawChannelId.contains("/")) {
                UUID channelId;
                try {
                    channelId = UUID.fromString(rawChannelId);
                } catch (IllegalArgumentException ex) {
                    log.warn("Rejected WebSocket SUBSCRIBE to invalid channel destination={} for userId={}", destination, userId);
                    throw new IllegalArgumentException("Invalid channel destination");
                }

                Conversation conversation = conversationRepository.findById(channelId)
                        .orElseThrow(() -> new IllegalArgumentException("Channel not found"));
                if (conversation.getType() != ConversationType.CHANNEL) {
                    log.warn("Rejected WebSocket SUBSCRIBE to non-channel conversationId={} for userId={}", channelId, userId);
                    throw new IllegalArgumentException("Destination is only valid for channels");
                }

                if (!conversation.isPublic()) {
                    boolean isMember = conversationMemberRepository.existsByConversationIdAndUserIdAndLeftAtIsNull(channelId, userId);
                    if (!isMember) {
                        log.warn("Rejected unauthorized private channel SUBSCRIBE channelId={} for userId={}", channelId, userId);
                        throw new IllegalArgumentException("Not authorized to subscribe to this channel");
                    }
                }
                return;
            }
        }

        log.warn("Rejected unauthorized WebSocket SUBSCRIBE destination={} for userId={}", destination, userId);
        throw new IllegalArgumentException("Unauthorized WebSocket subscription destination");
    }

    private void handleSend(StompHeaderAccessor accessor) {
        Principal principal = accessor.getUser();
        if (principal == null) {
            return;
        }
        try {
            UUID userId = UUID.fromString(principal.getName());
            boolean exists = userRepository.existsById(userId);
            if (!exists) {
                log.error("User {} is no longer active. Dropping message.", userId);
                throw new IllegalArgumentException("User session invalid");
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception e) {
            log.error("Failed to validate principal on SEND", e);
            throw new IllegalArgumentException("Invalid principal");
        }
    }

    private UUID extractAuthenticatedUserId(StompHeaderAccessor accessor, String errorMessage) {
        Principal principal = accessor.getUser();
        if (principal == null || principal.getName() == null) {
            throw new IllegalArgumentException(errorMessage);
        }
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid WebSocket principal");
        }
    }
}
