# Complete Chat & Messaging API Specification

## Overview
This document specifies the REST and WebSocket STOMP API contracts for conversations, messaging, member management, permissions, slow mode, invite links, reactions, contacts blocking, and media handling.

---

## 0. Standard REST Response & Error Envelopes

### Success Envelope (`ApiResponse<T>`)
All non-void, non-binary JSON responses returned by `@RestController` endpoints are automatically wrapped by `GlobalResponseHandler` into:

```json
{
  "timestamp": "2026-10-07T09:00:00Z",
  "status": 200,
  "message": "Success",
  "data": { ... }
}
```

- Endpoints returning `ResponseEntity<Void>` (e.g., `200 OK` empty body or `204 No Content`) and binary/resource converters are excluded from wrapping.

### Error Envelope (`GlobalExceptionHandler`)
Errors return:

```json
{
  "timestamp": "2026-10-07T09:00:00Z",
  "status": 400,
  "error": "VALIDATION_FAILED",
  "message": "Human-readable error description"
}
```

---

## 1. WebSocket Protocol & Authentication

### Endpoint & Setup
- **URL Path:** `/ws` (SockJS fallback enabled; raw WebSocket endpoint `/ws/websocket`)
- **Header Authentication:** JWT token sent in STOMP `CONNECT` frame:
  ```text
  Authorization: Bearer <JWT_TOKEN>
  ```
- **Destination Prefixes:**
  - Client publish prefix: `/app`
  - User queue prefix: `/user`
  - Personal user event queue: `/user/queue/chat`
  - Public large-channel topic: `/topic/channels/{conversationId}` (used for `CHANNEL` conversations exceeding 1000 active members)

---

## 2. WebSocket Event Envelope & Events

All WebSocket events pushed to `/user/queue/chat` or `/topic/channels/{conversationId}` use `WsEnvelope<T>`:

```json
{
  "event": "EVENT_TYPE",
  "timestamp": 1760000000000,
  "data": { ... }
}
```

### Supported Event Types (`WsEventType` + `ERROR`):
- `NEW_MESSAGE`: Delivered when a new text/media message is persisted and committed.
- `MESSAGE_EDITED`: Delivered when a message text is updated.
- `MESSAGE_DELETED`: Delivered when a message is soft-deleted.
- `MESSAGES_READ`: Delivered when a member marks messages as read.
- `MESSAGE_PINNED`: Delivered when a message is pinned in a conversation.
- `MESSAGE_UNPINNED`: Delivered when a message is unpinned.
- `MESSAGE_REACTION_CHANGED`: Delivered when emoji reactions on a message change.
- `COMMENT_COUNT_UPDATED`: Broadcast when a new comment is posted in a linked discussion thread.
- `CONVERSATION_UPDATED`: Delivered when group/channel info, settings, or slow mode changes.
- `MEMBER_JOINED`: Delivered when a member joins or is added to a conversation.
- `MEMBER_LEFT`: Delivered when a member leaves or is removed from a conversation.
- `INVITE_LINK_UPDATED`: Delivered when an invite link is created, updated, used, or revoked.
- `TYPING`: Broadcast when a user starts or stops typing.
- `USER_PRESENCE_CHANGED`: Broadcast when a user transitions online/offline.
- `NOTIFICATION_SETTINGS_UPDATED`: Sent to `/user/queue/chat` when the user updates notification preferences (multi-tab sync).
- `CONVERSATION_MUTE_UPDATED`: Sent to `/user/queue/chat` when the user mutes/unmutes a conversation or muted contact (multi-tab sync).
- `ERROR`: Delivered to the caller on WebSocket authorization/validation errors.

---

## 3. WebSocket Destinations (`/app`)

### 3.1 Send Message
- **Destination:** `/app/chat.send`
- **Payload (`ChatMessageRequest`):**
  ```json
  {
    "conversationId": "550e8400-e29b-41d4-a716-446655440000",
    "message": "Hello world",
    "mediaIds": ["6e0d5749-7b0d-4f0a-9ac0-c6c4fc7a1001"],
    "replyToMessageId": 120,
    "clientMessageId": "550e8400-e29b-41d4-a716-446655440999"
  }
  ```
- **Idempotency:** `clientMessageId` is enforced via unique partial index `(sender_id, client_message_id)`. Retrying with the same `clientMessageId` returns the previously saved message without duplication.

### 3.2 Read Receipt
- **Destination:** `/app/chat.read`
- **Payload (`ChatReadRequest`):**
  ```json
  {
    "conversationId": "550e8400-e29b-41d4-a716-446655440000",
    "lastReadMessageId": 125
  }
  ```

### 3.3 Typing Indicator
- **Destination:** `/app/chat.typing`
- **Payload (`ChatTypingRequest`):**
  ```json
  {
    "conversationId": "550e8400-e29b-41d4-a716-446655440000",
    "isTyping": true
  }
  ```

### 3.4 Presence Heartbeat
- **Destination:** `/app/presence/heartbeat`
- **Behavior:** Refreshes the user's online presence TTL in Redis (recommended client interval: 40s).

---

## 4. REST API - Conversation Management (`/api/conversations`)

*(All non-void payloads below are wrapped in `ApiResponse<T>`.)*

### 4.1 Get or Create Private Chat
- **POST** `/api/conversations/private/{targetUserId}`
- **Response:** `200 OK` -> `ConversationResponse`

### 4.2 Create Group or Channel
- **POST** `/api/conversations/group`
- **Request Body (`CreateGroupRequest`):**
  ```json
  {
    "title": "Development Team",
    "description": "Project discussion",
    "memberIds": ["user-uuid-1", "user-uuid-2"],
    "type": "GROUP"
  }
  ```
- **Response:** `200 OK` -> `ConversationResponse`

### 4.3 Get User Conversations (Inbox Summary)
- **GET** `/api/conversations`
- **Response:** `200 OK` -> `List<ConversationResponse>`
- **Behavior (Summary Split & Batched Read):**
  - Executed via `ConversationQueryService` (3-phase assembler: short `@Transactional(readOnly = true)` DB read via `ConversationInboxReadStore` port → single chunked Redis Pipeline for presence outside DB tx → in-memory assembly).
  - Includes `memberCount` for every conversation.
  - For `PRIVATE` conversations: returns the 2 active participants (with `online`/`lastSeen` and redacted `email: null`).
  - For `GROUP`/`CHANNEL` conversations: returns `participants: []` and `pinnedMessages: []` to keep inbox payloads lightweight; fetch full details on open via `GET /api/conversations/{conversationId}`.

### 4.3.1 Get Conversation Detail
- **GET** `/api/conversations/{conversationId}`
- **Access Control:** Requires active membership (`leftAt IS NULL`), or `isPublic = true`. Non-members of private conversations receive `403 NOT_IN_CONVERSATION`.
- **Response:** `200 OK` -> `ConversationResponse` (includes full `participants` with batch-resolved avatars, Redis-pipelined `online` status, redacted `email: null`, `memberCount`, and `pinnedMessages`).

### 4.4 Update & Delete Conversation
- **PUT** `/api/conversations/{conversationId}` -> `ConversationResponse` (Broadcasts `CONVERSATION_UPDATED`)
- **DELETE** `/api/conversations/{conversationId}` -> `204 No Content` (Owner only)

### 4.5 Member & Role Management
- **POST** `/api/conversations/{conversationId}/members`: Add user to group (`{ "userId": "UUID" }`) -> `ConversationResponse`
- **POST** `/api/conversations/{conversationId}/join`: Join public conversation -> `ConversationResponse`
- **POST** `/api/conversations/{conversationId}/leave`: Leave conversation -> `200 OK`
- **DELETE** `/api/conversations/{conversationId}/members/{userId}`: Remove member (Admin/Owner only) -> `200 OK`
- **PUT** `/api/conversations/{conversationId}/members/{userId}/role`: Change role (`{ "role": "MEMBER | ADMIN | OWNER" }`) -> `200 OK`
- **PUT** `/api/conversations/{conversationId}/members/me/mute`: Mute or unmute notifications for the current user (`ConversationResponse` includes `isMuted` and `mutedUntil`) -> `ConversationMuteResponse`
  - **Request Body (`UpdateMuteRequest`, optional)** or legacy query param `?isMuted=true`:
    ```json
    {
      "isMuted": true,
      "durationSeconds": 3600,
      "mutedUntil": null
    }
    ```
    - `durationSeconds`: `> 0` for timed mute (e.g. `3600` = 1h, `28800` = 8h, `172800` = 2 days), `-1` for permanent mute (`9999-12-31T00:00:00Z`), `0` to unmute.
  - **Response (`ConversationMuteResponse`):**
    ```json
    {
      "conversationId": "550e8400-e29b-41d4-a716-446655440000",
      "isMuted": true,
      "mutedUntil": "2026-12-04T10:55:00Z"
    }
    ```

### 4.6 Channel Post Views & Message Pinning
- **POST** `/api/conversations/{conversationId}/views`: Record unique post views (`{ "messageIds": [101, 102] }`) -> `200 OK`
- **POST** `/api/conversations/{conversationId}/pin/{messageId}`: Pin message (Broadcasts `MESSAGE_PINNED` & `NEW_MESSAGE` system notification) -> `ChatMessageResponse`
- **DELETE** `/api/conversations/{conversationId}/unpin/{messageId}`: Unpin message (Broadcasts `MESSAGE_UNPINNED`) -> `204 No Content`

### 4.7 Public Search
- **GET** `/api/conversations/search?query={keyword}`: Search public groups/channels -> `List<ConversationResponse>`
- **GET** `/api/conversations/by-username/{username}`: Find public conversation by custom username -> `ConversationResponse`

### 4.8 Permissions Management
- **PUT** `/api/conversations/{conversationId}/default-permissions`: Update default `MemberPermission` set (`{ "permissions": ["SEND_MESSAGES", ...] }`) -> `200 OK`
- **PUT** `/api/conversations/{conversationId}/members/{userId}/member-permissions`: Update member exception `MemberPermission` set (`{ "permissions": [...] }`) -> `200 OK`
- **PUT** `/api/conversations/{conversationId}/members/{userId}/admin-permissions`: Update `AdminPermission` set (`{ "permissions": [...] }`) -> `200 OK`
- **GET** `/api/conversations/{conversationId}/members/{userId}/permissions`: Retrieve effective member/admin permissions -> `UserDto`

### 4.9 Slow Mode
- **PUT** `/api/conversations/{conversationId}/slow-mode`
  - **Request (`SetSlowModeRequest`):** `{ "seconds": 30 }` (`0` to `86400`, where `0` disables slow mode)
  - **Response:** `200 OK` -> `ConversationResponse`
- **GET** `/api/conversations/{conversationId}/slow-mode`
  - **Response (`SlowModeStatusResponse`):**
    ```json
    {
      "conversationId": "550e8400-e29b-41d4-a716-446655440000",
      "slowModeDelaySeconds": 30,
      "remainingCooldownSeconds": 12
    }
    ```

---

## 5. REST API - Message Operations (`/api/messages`)

### 5.1 Sync Missed Messages (Catch-Up)
- **GET** `/api/messages/{conversationId}/sync?afterId=0&limit=100`
- **Response (`SyncMessagesResponse`):**
  ```json
  {
    "messages": [ ... ],
    "hasMore": false,
    "nextAfterId": 125
  }
  ```

### 5.2 Get Chat History
- **GET** `/api/messages/{conversationId}?cursor={lastMessageId}&size=50`
- **Response:** `200 OK` -> `List<ChatMessageResponse>` (Cursor pagination by message ID)

### 5.3 Edit & Delete Message
- **PUT** `/api/messages/{messageId}` (`EditMessageRequest`: `{"message": "New content", "mediaIds": [...]}`) -> `ChatMessageResponse` (Broadcasts `MESSAGE_EDITED`)
- **DELETE** `/api/messages/{messageId}` -> `204 No Content` (Broadcasts `MESSAGE_DELETED`)

### 5.4 Search Messages
- **GET** `/api/messages/{conversationId}/search?query={text}&date={YYYY-MM-DD}`
- **Response:** `200 OK` -> `List<ChatMessageResponse>`

### 5.5 Forward Message
- **POST** `/api/messages/{messageId}/forward`
- **Request (`ForwardMessageRequest`):**
  ```json
  {
    "targetConversationIds": ["uuid-conv-1", "uuid-conv-2"]
  }
  ```
- **Response:** `200 OK` -> `List<ChatMessageResponse>`

### 5.6 Fetch Channel Post Discussion Thread & Comments
- **GET** `/api/messages/{channelPostId}/discussion-thread?cursor={lastCommentId}&size=50`
- **Response (`DiscussionThreadResponse`):**
  ```json
  {
    "channelPostId": 101,
    "channelId": "uuid-channel",
    "groupRootMessageId": 201,
    "groupId": "uuid-group",
    "commentCount": 5,
    "rootMessage": { ... },
    "comments": [ ... ]
  }
  ```

---

## 6. REST API - Reactions (`/api/messages/{messageId}/reactions`)

- **POST** `/api/messages/{messageId}/reactions`
  - **Request (`ToggleReactionRequest`):** `{ "reaction": "👍" }`
  - **Response:** `200 OK` -> `List<MessageReactionDto>` (Toggles reaction add/remove/switch and broadcasts `MESSAGE_REACTION_CHANGED`).

---

## 7. REST API - Invite Links (`/api/conversations/{id}/invite-links` & `/api/invite`)

- **POST** `/api/conversations/{id}/invite-links`: Create invite link (`CreateInviteLinkRequest`) -> `InviteLinkResponse`
- **GET** `/api/conversations/{id}/invite-links`: List invite links for conversation -> `List<InviteLinkResponse>`
- **PUT** `/api/invite/{id}`: Update invite link settings (`UpdateInviteLinkRequest`) -> `InviteLinkResponse`
- **GET** `/api/invite/{inviteCode}`: Preview conversation info before joining -> `InviteLinkInfoResponse`
- **POST** `/api/invite/{inviteCode}/join`: Join conversation via invite code -> `InviteLinkResponse`
- **POST** `/api/invite/{id}/revoke`: Revoke an invite link -> `InviteLinkResponse`

---

## 8. REST API - Media Upload (`/api/media`)

- **POST** `/api/media/upload`: Upload file (`multipart/form-data`: `file`, optional `asFile=false`) -> `UploadResponseDto` with status `TEMP`.
- **POST** `/api/media/upload/avatar`: Upload avatar (`multipart/form-data`: `file`, `targetType` = `USER | CONVERSATION`, optional `targetId`) -> `UploadResponseDto`.
- **DELETE** `/api/media/{mediaId}`: Delete uploaded temporary media -> `204 No Content`.

---

## 9. REST API - Discussion Group (`/api/conversations/{channelId}/discussion`)

- **POST** `/api/conversations/{channelId}/discussion/link`: Link discussion group (`{ "groupId": "UUID" }`) -> `DiscussionGroupInfoResponse`
- **DELETE** `/api/conversations/{channelId}/discussion/unlink`: Unlink discussion group -> `204 No Content`
- **GET** `/api/conversations/{channelId}/discussion`: Get linked discussion group info -> `DiscussionGroupInfoResponse`

---

## 10. REST API - Contacts (`/api/contacts`)

- **POST** `/api/contacts`: Add contact (`AddContactRequest`) -> `200 OK`
- **GET** `/api/contacts`: Paginated contacts (`Pageable`) -> `Page<ContactResponse>`
- **GET** `/api/contacts/blocked`: Paginated blocked contacts (`Pageable`) -> `Page<ContactResponse>`
- **GET** `/api/contacts/{contactId}`: Contact detail -> `ContactResponse`
- **PATCH** `/api/contacts/{contactId}`: Update alias, mute, or block status (`UpdateContactRequest`) -> `200 OK`
- **DELETE** `/api/contacts/{contactId}`: Remove contact -> `204 No Content`

---

## 11. REST API - Notification Settings (`/api/users/me/notification-settings`)

- **GET** `/api/users/me/notification-settings`: Get current user's notification preferences (returns defaults if not customized yet) -> `NotificationSettingsDto`
- **PUT** `/api/users/me/notification-settings`: Partially or fully update notification preferences (broadcasts `NOTIFICATION_SETTINGS_UPDATED` to `/user/queue/chat`) -> `NotificationSettingsDto`
  - **Payload (`NotificationSettingsDto` / `UpdateNotificationSettingsRequest`):**
    ```json
    {
      "privateEnabled": true,
      "groupEnabled": true,
      "channelEnabled": true,
      "soundEnabled": true,
      "previewEnabled": true,
      "desktopEnabled": true,
      "muteMentionOverride": true
    }
    ```

---

## 12. REST API - Offline Push Tokens (`/api/push/tokens`)

- **POST** `/api/push/tokens`: Register or reassign an FCM device token (`RegisterPushTokenRequest`) -> `200 OK`
  - **Request Body:**
    ```json
    {
      "token": "fcm_registration_token_string",
      "platform": "WEB",
      "deviceInfo": "Chrome on Windows"
    }
    ```
  - **Behavior:** Upserts by `token` (transfers ownership to the authenticated user on shared browsers) and caps stored tokens at 10 per user (evicting oldest `last_seen_at`).
- **DELETE** `/api/push/tokens`: Unregister an FCM token on logout (`UnregisterPushTokenRequest` body `{ "token": "..." }` or query param `?token=...`) -> `204 No Content`
