-- Non-blocking performance indexes (requires executeInTransaction=false in sidecar .conf)

-- 1. Accelerate WITH RECURSIVE thread_tree queries in MessageRepository
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_messages_reply_to
    ON messages (reply_to_message_id)
    WHERE reply_to_message_id IS NOT NULL;

-- 2. Accelerate Phase 2A inbox query driven from active conversation_members per user
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_conversation_members_user_active
    ON conversation_members (user_id, conversation_id)
    WHERE left_at IS NULL;

-- 3. Accelerate case-insensitive substring message search (LIKE '%query%')
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_messages_body_trgm
    ON messages USING gin (lower(body) gin_trgm_ops)
    WHERE deleted = false AND body IS NOT NULL;

-- 4. Accelerate public conversation discovery (title & username substring search)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_conversations_title_trgm
    ON conversations USING gin (lower(title) gin_trgm_ops)
    WHERE is_public = true AND title IS NOT NULL;

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_conversations_username_trgm
    ON conversations USING gin (lower(username) gin_trgm_ops)
    WHERE is_public = true AND username IS NOT NULL;
