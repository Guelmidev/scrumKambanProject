-- V1: Core schema for Auth, Users, Teams, Invitations, Projects, Backlog Items, Checklist, Comments, Audit Logs

CREATE TABLE users (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255),
    auth_provider VARCHAR(20) NOT NULL CHECK (auth_provider IN ('LOCAL', 'GOOGLE')),
    github_username VARCHAR(100),
    avatar_url TEXT,
    theme_preference VARCHAR(20) NOT NULL DEFAULT 'SYSTEM' CHECK (theme_preference IN ('LIGHT', 'DARK', 'SYSTEM')),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_users_github_username ON users (LOWER(github_username));

CREATE TABLE teams (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    slug VARCHAR(140) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE team_members (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL CHECK (role IN ('OWNER', 'PO', 'SM', 'DEV')),
    joined_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_team_members_team_user UNIQUE (team_id, user_id)
);

CREATE TABLE team_invitations (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    type VARCHAR(20) NOT NULL CHECK (type IN ('CODE', 'EMAIL')),
    code VARCHAR(20) UNIQUE,
    target_email VARCHAR(255),
    role VARCHAR(20) NOT NULL CHECK (role IN ('PO', 'SM', 'DEV')),
    expires_at TIMESTAMPTZ,
    max_uses INT,
    used_count INT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    created_by UUID NOT NULL REFERENCES users(id)
);

CREATE TABLE projects (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    project_key VARCHAR(10) NOT NULL,
    methodology VARCHAR(20) NOT NULL CHECK (methodology IN ('SCRUM', 'KANBAN', 'SIMPLE')),
    wip_in_progress_limit INT NOT NULL DEFAULT 3,
    wip_review_limit INT NOT NULL DEFAULT 3,
    auto_move_to_review_on_push BOOLEAN NOT NULL DEFAULT TRUE,
    simple_use_in_review BOOLEAN NOT NULL DEFAULT FALSE,
    approval_mode VARCHAR(20) NOT NULL DEFAULT 'PO_SM' CHECK (approval_mode IN ('PO_SM', 'PEER_REVIEW')),
    github_repo_url VARCHAR(255),
    github_webhook_secret VARCHAR(255),
    item_sequence INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE backlog_items (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    sprint_id UUID,
    item_key VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    type VARCHAR(20) NOT NULL DEFAULT 'TASK' CHECK (type IN ('STORY', 'BUG', 'TASK')),
    status VARCHAR(20) NOT NULL CHECK (status IN ('BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE')),
    story_points INT CHECK (story_points IS NULL OR story_points IN (1, 2, 3, 5, 8, 13)),
    keywords TEXT[],
    priority VARCHAR(20) NOT NULL DEFAULT 'MEDIUM' CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    assignee_id UUID REFERENCES users(id) ON DELETE SET NULL,
    position INT NOT NULL DEFAULT 0,
    is_blocked BOOLEAN NOT NULL DEFAULT FALSE,
    block_reason VARCHAR(255),
    added_after_sprint_start BOOLEAN NOT NULL DEFAULT FALSE,
    scheduled_start TIMESTAMPTZ,
    scheduled_end TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    deleted_at TIMESTAMPTZ,
    version INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_backlog_items_project_key UNIQUE (project_id, item_key)
);

CREATE INDEX idx_backlog_items_project_status ON backlog_items (project_id, status);
CREATE INDEX idx_backlog_items_project_assignee_status ON backlog_items (project_id, assignee_id, status);

CREATE TABLE checklist_items (
    id UUID PRIMARY KEY,
    item_id UUID NOT NULL REFERENCES backlog_items(id) ON DELETE CASCADE,
    text VARCHAR(255) NOT NULL,
    is_completed BOOLEAN NOT NULL DEFAULT FALSE,
    position INT NOT NULL DEFAULT 0
);

CREATE TABLE task_comments (
    id UUID PRIMARY KEY,
    item_id UUID NOT NULL REFERENCES backlog_items(id) ON DELETE CASCADE,
    author_id UUID NOT NULL REFERENCES users(id),
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE audit_logs (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    item_id UUID REFERENCES backlog_items(id) ON DELETE SET NULL,
    sprint_id UUID,
    actor_id UUID REFERENCES users(id) ON DELETE SET NULL,
    field VARCHAR(60) NOT NULL,
    old_value TEXT,
    new_value TEXT,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_audit_logs_item_created ON audit_logs (item_id, created_at);
CREATE INDEX idx_audit_logs_project_created ON audit_logs (project_id, created_at);
