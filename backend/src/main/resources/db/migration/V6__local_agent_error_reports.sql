CREATE TABLE IF NOT EXISTS local_agent_error_reports (
    id UUID PRIMARY KEY,
    worker_id VARCHAR(128),
    platform_os VARCHAR(64) NOT NULL,
    os_version VARCHAR(128),
    architecture VARCHAR(32),
    app_version VARCHAR(64) NOT NULL,
    agent_version VARCHAR(64),
    action VARCHAR(128) NOT NULL,
    server_url VARCHAR(512),
    friendly_message TEXT NOT NULL,
    raw_error TEXT NOT NULL,
    user_note TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    occurred_at TIMESTAMPTZ NOT NULL,
    reported_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    acknowledged_by VARCHAR(128),
    resolved_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_la_error_reports_reported_at
    ON local_agent_error_reports (reported_at DESC);

CREATE INDEX IF NOT EXISTS idx_la_error_reports_status
    ON local_agent_error_reports (status);

CREATE INDEX IF NOT EXISTS idx_la_error_reports_platform
    ON local_agent_error_reports (platform_os);
