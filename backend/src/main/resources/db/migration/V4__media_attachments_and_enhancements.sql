-- V4: Media attachments, task covers, ageing WIP timestamp, retro conversion, project branding, commit stats

CREATE TABLE item_attachments (
    id UUID PRIMARY KEY,
    item_id UUID NOT NULL REFERENCES backlog_items(id) ON DELETE CASCADE,
    comment_id UUID REFERENCES task_comments(id) ON DELETE CASCADE,
    uploaded_by UUID NOT NULL REFERENCES users(id),
    original_filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(512) NOT NULL UNIQUE,
    mime_type VARCHAR(120) NOT NULL,
    size_bytes BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_item_attachments_item ON item_attachments (item_id, created_at DESC);

ALTER TABLE backlog_items
    ADD COLUMN cover_attachment_id UUID REFERENCES item_attachments(id) ON DELETE SET NULL,
    ADD COLUMN status_changed_at TIMESTAMPTZ;

UPDATE backlog_items
SET status_changed_at = COALESCE(started_at, created_at)
WHERE status_changed_at IS NULL;

ALTER TABLE retrospective_notes
    ADD COLUMN converted_item_id UUID REFERENCES backlog_items(id) ON DELETE SET NULL;

ALTER TABLE projects
    ADD COLUMN logo_url TEXT,
    ADD COLUMN banner_url TEXT;

ALTER TABLE github_commit_links
    ADD COLUMN files_changed INT,
    ADD COLUMN additions INT,
    ADD COLUMN deletions INT;
