-- V5: Phase 1 Personal Agent Concurrent Indexes (Non-Transactional via V5__personal_agent_concurrent_indexes.sql.conf)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_dispatch_queue_personal_poll
    ON execution_dispatch_queue (target_scope, target_owner_user_id, target_worker_id, priority ASC, next_visible_at ASC)
    WHERE status = 'QUEUED' AND target_scope = 'PERSONAL_AGENT';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_executions_target_owner
    ON executions (execution_target, target_worker_id, start_time DESC)
    WHERE execution_target IS NOT NULL;
