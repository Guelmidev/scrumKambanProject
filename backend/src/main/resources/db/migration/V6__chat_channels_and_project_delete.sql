-- V6: Custom chat channels (public/private), project-scoped chat channels, and support for project deletion

CREATE TABLE chat_channels (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    name VARCHAR(60) NOT NULL,
    description VARCHAR(255),
    is_private BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_chat_channels_team_name UNIQUE (team_id, name)
);

CREATE TABLE chat_channel_members (
    channel_id UUID NOT NULL REFERENCES chat_channels(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (channel_id, user_id)
);

ALTER TABLE chat_messages
    ADD COLUMN project_id UUID REFERENCES projects(id) ON DELETE CASCADE,
    ADD COLUMN channel_id UUID REFERENCES chat_channels(id) ON DELETE CASCADE;

ALTER TABLE chat_messages
    DROP CONSTRAINT IF EXISTS chat_messages_channel_type_check;

ALTER TABLE chat_messages
    ADD CONSTRAINT chat_messages_channel_type_check
    CHECK (channel_type IN ('TEAM', 'PROJECT', 'CHANNEL', 'DM'));

CREATE INDEX idx_chat_project_created ON chat_messages (project_id, created_at DESC);
CREATE INDEX idx_chat_channel_created ON chat_messages (channel_id, created_at DESC);
