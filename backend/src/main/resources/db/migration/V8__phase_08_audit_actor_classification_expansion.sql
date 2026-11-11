-- ==============================================================================
-- OpenAutomate Phase 08 Additive Migration V8
-- Expand Security Audit Actor Classification Check Constraint
-- ==============================================================================
-- Permits internal actors with 'system:%', 'service:%', or 'worker:%' prefixes
-- to have NULL client_ip, eliminating fabricated loopback (127.0.0.1) attribution
-- for non-HTTP, background, worker, and scheduled platform operations.
-- ==============================================================================

ALTER TABLE security_audit_events DROP CONSTRAINT IF EXISTS ck_security_audit_client_ip;

ALTER TABLE security_audit_events ADD CONSTRAINT ck_security_audit_client_ip CHECK (
    actor_username LIKE 'system:%' OR
    actor_username LIKE 'service:%' OR
    actor_username LIKE 'worker:%' OR
    client_ip IS NOT NULL
);

