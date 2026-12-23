-- V5: Real-time SSE, Team Chat & DMs, Teams/Slack webhook, comment editing/@mentions, performance indexes

ALTER TABLE task_comments
    ADD COLUMN updated_at TIMESTAMPTZ;

ALTER TABLE projects
    ADD COLUMN chat_webhook_url TEXT;

ALTER TABLE notifications
    DROP CONSTRAINT IF EXISTS notifications_type_check;

ALTER TABLE notifications
    ADD CONSTRAINT notifications_type_check
    CHECK (type IN ('ASSIGNED', 'REVIEW_REQUESTED', 'CHANGES_REQUESTED', 'INVITATION', 'MENTIONED', 'DIRECT_MESSAGE'));

CREATE TABLE chat_messages (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    channel_type VARCHAR(16) NOT NULL CHECK (channel_type IN ('TEAM', 'DM')),
    sender_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    recipient_id UUID REFERENCES users(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ
);

CREATE INDEX idx_chat_team_channel_created
    ON chat_messages (team_id, channel_type, created_at DESC);

CREATE INDEX idx_chat_team_dm_pair_created
    ON chat_messages (team_id, sender_id, recipient_id, created_at DESC);
