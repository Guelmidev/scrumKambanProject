-- V3: GitHub Commit Links for deterministic keyword matching and webhook idempotency

CREATE TABLE github_commit_links (
    id UUID PRIMARY KEY,
    item_id UUID NOT NULL REFERENCES backlog_items(id) ON DELETE CASCADE,
    delivery_id VARCHAR(100) NOT NULL UNIQUE,
    commit_sha VARCHAR(40) NOT NULL,
    commit_message TEXT NOT NULL,
    branch VARCHAR(150) NOT NULL,
    author_username VARCHAR(100),
    author_email VARCHAR(255),
    commit_url TEXT NOT NULL,
    compare_url TEXT,
    match_score NUMERIC(4,3) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('LINKED', 'SUGGESTED', 'IGNORED')),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_github_commit_links_item_created ON github_commit_links (item_id, created_at DESC);
CREATE INDEX idx_github_commit_links_item_status ON github_commit_links (item_id, status);
