-- V7: Chat unread read states & task dependencies with auto-unblock notification

ALTER TABLE notifications
    DROP CONSTRAINT IF EXISTS notifications_type_check;

ALTER TABLE notifications
    ADD CONSTRAINT notifications_type_check
    CHECK (type IN (
        'ASSIGNED',
        'REVIEW_REQUESTED',
        'CHANGES_REQUESTED',
        'INVITATION',
        'MENTIONED',
        'DIRECT_MESSAGE',
        'DEPENDENCY_UNBLOCKED'
    ));

CREATE TABLE chat_read_states (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scope_key VARCHAR(80) NOT NULL,
    last_read_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_chat_read_state UNIQUE (team_id, user_id, scope_key)
);

CREATE INDEX idx_chat_read_states_team_user
    ON chat_read_states (team_id, user_id);

CREATE TABLE item_dependencies (
    id UUID PRIMARY KEY,
    item_id UUID NOT NULL REFERENCES backlog_items(id) ON DELETE CASCADE,
    depends_on_item_id UUID NOT NULL REFERENCES backlog_items(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_item_dependency UNIQUE (item_id, depends_on_item_id),
    CONSTRAINT chk_item_dep_not_self CHECK (item_id <> depends_on_item_id)
);

CREATE INDEX idx_item_dependencies_item
    ON item_dependencies (item_id);

CREATE INDEX idx_item_dependencies_depends_on
    ON item_dependencies (depends_on_item_id);
