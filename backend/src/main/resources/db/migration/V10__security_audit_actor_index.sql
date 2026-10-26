-- Migration V10: Index for security audit actor filtering (Milestone 12, Phase 2)
CREATE INDEX IF NOT EXISTS idx_security_audit_user_id ON security_audit_events (user_id);
CREATE INDEX IF NOT EXISTS idx_security_audit_user_email ON security_audit_events (user_email);
