-- Migration V11: Functional index with varchar_pattern_ops for case-insensitive actor prefix queries (Milestone 12, Phase 2)
CREATE INDEX IF NOT EXISTS idx_security_audit_lower_user_email
    ON security_audit_events (lower(user_email) varchar_pattern_ops);
