package com.leanhduc.telegramclone.controller;

import com.leanhduc.telegramclone.dto.conversation.CreateGroupRequest;
import com.leanhduc.telegramclone.dto.conversation.AddMemberRequest;
import com.leanhduc.telegramclone.dto.conversation.DiscussionGroupInfoResponse;
import com.leanhduc.telegramclone.dto.conversation.LinkDiscussionGroupRequest;
import com.leanhduc.telegramclone.dto.conversation.UpdateConversationRequest;
import com.leanhduc.telegramclone.dto.conversation.UpdateDefaultPermissionsRequest;
import com.leanhduc.telegramclone.dto.conversation.UpdateMemberPermissionsRequest;
import com.leanhduc.telegramclone.dto.conversation.UpdateAdminPermissionsRequest;
import com.leanhduc.telegramclone.dto.conversation.UpdateMuteRequest;
import com.leanhduc.telegramclone.dto.conversation.UpdateRoleRequest;
import com.leanhduc.telegramclone.dto.conversation.ConversationResponse;
import com.leanhduc.telegramclone.dto.conversation.SetSlowModeRequest;
import com.leanhduc.telegramclone.dto.conversation.SlowModeStatusResponse;
import com.leanhduc.telegramclone.dto.notification.ConversationMuteResponse;
import com.leanhduc.telegramclone.dto.user.UserDto;
import com.leanhduc.telegramclone.service.conversation.IConversationService;
import com.leanhduc.telegramclone.service.conversation.query.IConversationQueryService;
import com.leanhduc.telegramclone.service.message.IMessageService;
import com.leanhduc.telegramclone.dto.message.ChannelViewsRequest;
import com.leanhduc.telegramclone.dto.message.ChatMessageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final IConversationService conversationService;
    private final IConversationQueryService conversationQueryService;
    private final IMessageService messageService;

    @PostMapping("/private/{targetUserId}")
    public ResponseEntity<ConversationResponse> getOrCreatePrivateChat(
            @PathVariable UUID targetUserId,
            Principal principal
    ) {
        UUID currentUserId = UUID.fromString(principal.getName());
        ConversationResponse response = conversationService.getOrCreatePrivateConversation(currentUserId, targetUserId);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/group")
    public ResponseEntity<ConversationResponse> createGroup(
            @Valid @RequestBody CreateGroupRequest request,
            Principal principal
    ) {
        UUID currentUserId = UUID.fromString(principal.getName());
        ConversationResponse response = conversationService.createGroupConversation(currentUserId, request);

        return ResponseEntity.ok(response);
    }

    @GetMapping()
    public ResponseEntity<List<ConversationResponse>> getAllConversations(Principal principal) {
        UUID userId = UUID.fromString(principal.getName());
        List<ConversationResponse> conversations = conversationQueryService.getInboxSummaries(userId);
        return ResponseEntity.ok(conversations);
    }

    @PostMapping("/{conversationId}/leave")
    public ResponseEntity<Void> leaveConversation(
            @PathVariable UUID conversationId,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        conversationService.leaveConversation(userId, conversationId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{conversationId}/members")
    public ResponseEntity<ConversationResponse> addMember(
            @PathVariable UUID conversationId,
            @Valid @RequestBody AddMemberRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        ConversationResponse response = conversationService.addMember(requesterId, conversationId, request.getUserId());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{conversationId}/join")
    public ResponseEntity<ConversationResponse> joinConversation(
            @PathVariable UUID conversationId,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        ConversationResponse response = conversationService.addMember(userId, conversationId, userId);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{conversationId}")
    public ResponseEntity<ConversationResponse> updateConversation(
            @PathVariable UUID conversationId,
            @Valid @RequestBody UpdateConversationRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        ConversationResponse response = conversationService.updateConversation(requesterId, conversationId, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{conversationId}")
    public ResponseEntity<Void> deleteConversation(
            @PathVariable UUID conversationId,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        conversationService.deleteConversation(requesterId, conversationId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{conversationId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable UUID conversationId,
            @PathVariable UUID userId,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        conversationService.removeMember(requesterId, conversationId, userId);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/{conversationId}/members/{userId}/role")
    public ResponseEntity<Void> updateMemberRole(
            @PathVariable UUID conversationId,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateRoleRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        conversationService.updateMemberRole(requesterId, conversationId, userId, request.getRole());
        return ResponseEntity.ok().build();
    }

    @PutMapping("/{conversationId}/members/me/mute")
    public ResponseEntity<ConversationMuteResponse> updateMemberMute(
            @PathVariable UUID conversationId,
            @RequestParam(required = false) Boolean isMuted,
            @RequestBody(required = false) UpdateMuteRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        UpdateMuteRequest effectiveRequest = request != null
                ? request
                : new UpdateMuteRequest(isMuted, null, null);
        ConversationMuteResponse response = conversationService.updateMemberMute(
                requesterId, conversationId, effectiveRequest
        );
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{conversationId}/views")
    public ResponseEntity<Void> incrementViews(
            @PathVariable UUID conversationId,
            @Valid @RequestBody ChannelViewsRequest request,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        messageService.incrementViews(userId, conversationId, request.messageIds());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{conversationId}/pin/{messageId}")
    public ResponseEntity<ChatMessageResponse> pinMessage(
            @PathVariable UUID conversationId,
            @PathVariable Long messageId,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        ChatMessageResponse pinnedResponse = messageService.pinMessage(userId, conversationId, messageId).pinnedMessage();
        return ResponseEntity.ok(pinnedResponse);
    }

    @DeleteMapping("/{conversationId}/unpin/{messageId}")
    public ResponseEntity<Void> unpinMessage(
            @PathVariable UUID conversationId,
            @PathVariable Long messageId,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        messageService.unpinMessage(userId, conversationId, messageId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/search")
    public ResponseEntity<List<ConversationResponse>> searchPublicConversations(@RequestParam String query) {
        return ResponseEntity.ok(conversationService.searchPublicConversations(query));
    }

    @GetMapping("/by-username/{username}")
    public ResponseEntity<ConversationResponse> getPublicConversationByUsername(@PathVariable String username) {
        return ResponseEntity.ok(conversationService.getPublicConversationByUsername(username));
    }

    @GetMapping("/{conversationId}")
    public ResponseEntity<ConversationResponse> getConversationDetail(
            @PathVariable UUID conversationId,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        ConversationResponse response = conversationQueryService.getConversationDetail(userId, conversationId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{channelId}/discussion/link")
    public ResponseEntity<DiscussionGroupInfoResponse> linkDiscussionGroup(
            @PathVariable UUID channelId,
            @Valid @RequestBody LinkDiscussionGroupRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        DiscussionGroupInfoResponse response = conversationService.linkDiscussionGroup(channelId, request.groupId(), requesterId);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{channelId}/discussion/unlink")
    public ResponseEntity<Void> unlinkDiscussionGroup(
            @PathVariable UUID channelId,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        conversationService.unlinkDiscussionGroup(channelId, requesterId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{channelId}/discussion")
    public ResponseEntity<DiscussionGroupInfoResponse> getLinkedDiscussionGroup(
            @PathVariable UUID channelId,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        DiscussionGroupInfoResponse response = conversationService.getLinkedDiscussionGroup(channelId, requesterId);
        return ResponseEntity.ok(response);
    }

    // ================= PERMISSIONS ENDPOINTS =================

    @PutMapping("/{conversationId}/default-permissions")
    public ResponseEntity<Void> updateDefaultPermissions(
            @PathVariable UUID conversationId,
            @Valid @RequestBody UpdateDefaultPermissionsRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        conversationService.updateDefaultPermissions(requesterId, conversationId, request);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/{conversationId}/members/{userId}/member-permissions")
    public ResponseEntity<Void> updateMemberPermissions(
            @PathVariable UUID conversationId,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateMemberPermissionsRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        conversationService.updateMemberPermissions(requesterId, conversationId, userId, request);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/{conversationId}/members/{userId}/admin-permissions")
    public ResponseEntity<Void> updateAdminPermissions(
            @PathVariable UUID conversationId,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateAdminPermissionsRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        conversationService.updateAdminPermissions(requesterId, conversationId, userId, request);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{conversationId}/members/{userId}/permissions")
    public ResponseEntity<UserDto> getMemberPermissions(
            @PathVariable UUID conversationId,
            @PathVariable UUID userId,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        UserDto response = conversationService.getMemberPermissions(requesterId, conversationId, userId);
        return ResponseEntity.ok(response);
    }

    // ================= SLOW MODE ENDPOINTS =================

    @PutMapping("/{conversationId}/slow-mode")
    public ResponseEntity<ConversationResponse> setSlowMode(
            @PathVariable UUID conversationId,
            @Valid @RequestBody SetSlowModeRequest request,
            Principal principal
    ) {
        UUID requesterId = UUID.fromString(principal.getName());
        ConversationResponse response = conversationService.setSlowMode(requesterId, conversationId, request.seconds());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{conversationId}/slow-mode")
    public ResponseEntity<SlowModeStatusResponse> getSlowModeStatus(
            @PathVariable UUID conversationId,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        SlowModeStatusResponse response = conversationService.getSlowModeStatus(userId, conversationId);
        return ResponseEntity.ok(response);
    }
}