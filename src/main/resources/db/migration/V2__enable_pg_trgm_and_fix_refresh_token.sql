-- Enable pg_trgm extension for GIN trigram indexes supporting LIKE '%...%' searches
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Idempotent guard for pre-existing databases upgrading refresh_tokens.token from varchar(36) to SHA-256 varchar(64)
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'refresh_tokens'
          AND column_name = 'token'
          AND character_maximum_length IS NOT NULL
          AND character_maximum_length < 64
    ) THEN
        ALTER TABLE refresh_tokens ALTER COLUMN token TYPE varchar(64);
    END IF;
END $$;
