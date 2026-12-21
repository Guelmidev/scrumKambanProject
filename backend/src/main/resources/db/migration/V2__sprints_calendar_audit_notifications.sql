-- V2: Sprints, Calendar Events, Notifications, Retrospective Notes, and Sprint Foreign Keys

CREATE TABLE sprints (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    goal TEXT,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PLANNED', 'ACTIVE', 'CLOSED')),
    initial_committed_points INT NOT NULL DEFAULT 0,
    started_at TIMESTAMPTZ,
    closed_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX uq_one_active_sprint_per_project
    ON sprints(project_id)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_sprints_project_status ON sprints (project_id, status);

ALTER TABLE backlog_items
    ADD CONSTRAINT fk_backlog_items_sprint
    FOREIGN KEY (sprint_id) REFERENCES sprints(id) ON DELETE SET NULL;

ALTER TABLE audit_logs
    ADD CONSTRAINT fk_audit_logs_sprint
    FOREIGN KEY (sprint_id) REFERENCES sprints(id) ON DELETE SET NULL;

CREATE INDEX idx_audit_logs_sprint_created ON audit_logs (sprint_id, created_at);

CREATE TABLE calendar_events (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    sprint_id UUID REFERENCES sprints(id) ON DELETE SET NULL,
    title VARCHAR(150) NOT NULL,
    type VARCHAR(20) NOT NULL CHECK (type IN ('DAILY', 'PLANNING', 'REVIEW', 'RETRO', 'CUSTOM')),
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    recurrence_rule VARCHAR(20) NOT NULL DEFAULT 'NONE' CHECK (recurrence_rule IN ('NONE', 'DAILY', 'WEEKDAYS', 'WEEKLY')),
    recurrence_until DATE,
    color VARCHAR(20) NOT NULL,
    created_by UUID NOT NULL REFERENCES users(id)
);

CREATE INDEX idx_calendar_events_project_start ON calendar_events (project_id, start_at);

CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    project_id UUID REFERENCES projects(id) ON DELETE CASCADE,
    type VARCHAR(30) NOT NULL CHECK (type IN ('ASSIGNED', 'REVIEW_REQUESTED', 'CHANGES_REQUESTED', 'INVITATION')),
    message VARCHAR(255) NOT NULL,
    target_url VARCHAR(255) NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at);

CREATE TABLE retrospective_notes (
    id UUID PRIMARY KEY,
    sprint_id UUID NOT NULL REFERENCES sprints(id) ON DELETE CASCADE,
    category VARCHAR(20) NOT NULL CHECK (category IN ('WENT_WELL', 'TO_IMPROVE', 'ACTION_ITEM')),
    content TEXT NOT NULL,
    owner_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_retro_notes_sprint_created ON retrospective_notes (sprint_id, created_at);
