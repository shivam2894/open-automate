-- ==============================================================================
-- OpenAutomate - Flyway Migration V13: Distributed Execution Grid & Remote Workers
-- Milestone 11, Phase 11B
-- ==============================================================================

-- 1. Execution Workers Registry
CREATE TABLE execution_workers (
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45),
    os VARCHAR(32) NOT NULL,            -- LINUX, WINDOWS, DARWIN
    os_version VARCHAR(64),
    architecture VARCHAR(32) NOT NULL,  -- x86_64, aarch64
    cpu_cores INTEGER NOT NULL DEFAULT 1,
    memory_mb INTEGER NOT NULL DEFAULT 1024,
    max_concurrency INTEGER NOT NULL DEFAULT 2,
    active_concurrency INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL,        -- REGISTERED, ONLINE, BUSY, DRAINING, OFFLINE, TERMINATED
    session_token_hash VARCHAR(64),     -- SHA-256 digest of active owk_sess_ token
    session_token_expires_at TIMESTAMP WITH TIME ZONE,
    labels JSONB NOT NULL DEFAULT '[]'::jsonb,
    registered_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    drained_at TIMESTAMP WITH TIME ZONE,
    terminated_at TIMESTAMP WITH TIME ZONE,
    metadata JSONB,
    CONSTRAINT pk_execution_workers PRIMARY KEY (worker_id, worker_incarnation_id)
);

CREATE INDEX idx_execution_workers_status ON execution_workers (status, last_heartbeat_at);
CREATE INDEX idx_execution_workers_session_token ON execution_workers (session_token_hash) WHERE session_token_hash IS NOT NULL;
CREATE INDEX idx_execution_workers_labels ON execution_workers USING gin (labels);

-- 2. Worker Browser Capabilities
CREATE TABLE execution_worker_capabilities (
    id VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    browser_engine VARCHAR(32) NOT NULL, -- CHROMIUM, FIREFOX, WEBKIT
    browser_channel VARCHAR(32),        -- chromium, chrome, msedge, firefox, webkit
    browser_version VARCHAR(64) NOT NULL,
    playwright_revision VARCHAR(64) NOT NULL,
    supports_headless BOOLEAN NOT NULL DEFAULT TRUE,
    supports_headed BOOLEAN NOT NULL DEFAULT FALSE,
    executable_path VARCHAR(512),
    detected_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_worker_capabilities PRIMARY KEY (id),
    CONSTRAINT fk_worker_capabilities_worker FOREIGN KEY (worker_id, worker_incarnation_id)
        REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE CASCADE,
    CONSTRAINT uq_worker_capability UNIQUE (worker_id, worker_incarnation_id, browser_engine, browser_channel)
);

CREATE INDEX idx_worker_capabilities_engine ON execution_worker_capabilities (browser_engine, browser_channel);

-- 3. Execution Dispatch Queue (Atomic schema baseline for Phase 11C)
CREATE TABLE execution_dispatch_queue (
    queue_id VARCHAR(64) NOT NULL,
    execution_id VARCHAR(64) NOT NULL,
    suite_execution_id VARCHAR(64),
    project_id VARCHAR(64) NOT NULL,
    priority INTEGER NOT NULL DEFAULT 100, -- Lower number = higher priority
    required_browser_engine VARCHAR(32) NOT NULL,
    required_browser_channel VARCHAR(32),
    required_browser_version VARCHAR(64),
    required_labels JSONB DEFAULT '[]'::jsonb,
    payload JSONB NOT NULL,                -- Self-contained ExecutionAssignmentPackage
    status VARCHAR(32) NOT NULL,           -- QUEUED, CLAIMED, ASSIGNED, COMPLETED, RETRY_PENDING, DEAD_LETTER, CANCELLED
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 3,
    enqueued_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    next_visible_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    assigned_at TIMESTAMP WITH TIME ZONE,
    assigned_worker_id VARCHAR(64),
    assigned_worker_incarnation_id VARCHAR(36),
    CONSTRAINT pk_execution_dispatch_queue PRIMARY KEY (queue_id),
    CONSTRAINT uq_dispatch_queue_execution UNIQUE (execution_id),
    CONSTRAINT fk_dispatch_queue_execution FOREIGN KEY (execution_id)
        REFERENCES executions (id) ON DELETE CASCADE
);

CREATE INDEX idx_dispatch_queue_pending 
    ON execution_dispatch_queue (priority ASC, next_visible_at ASC) 
    WHERE status = 'QUEUED';

-- 4. Worker Execution Assignments (Immutable Historical Attempt Ledger for Phase 11C)
CREATE TABLE execution_worker_assignments (
    assignment_id VARCHAR(64) NOT NULL,
    execution_id VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    claim_generation BIGINT NOT NULL DEFAULT 1,
    attempt_number INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL,          -- ASSIGNED, RUNNING, COMPLETED, FAILED, FENCED, CANCELLED
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    acknowledged_at TIMESTAMP WITH TIME ZONE,
    started_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE,
    last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    error_summary TEXT,
    CONSTRAINT pk_worker_assignments PRIMARY KEY (assignment_id),
    CONSTRAINT fk_worker_assignments_execution FOREIGN KEY (execution_id)
        REFERENCES executions (id) ON DELETE CASCADE
);

CREATE INDEX idx_worker_assignments_worker ON execution_worker_assignments (worker_id, status);
CREATE INDEX idx_worker_assignments_exec ON execution_worker_assignments (execution_id, claim_generation);

