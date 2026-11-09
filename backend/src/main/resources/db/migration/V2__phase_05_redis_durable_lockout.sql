-- OpenAutomate Migration Phase 05: Forward-Only Flyway Migration
-- Redis 7.2+ Integration: Two-Layer Authentication Rate Limiting & Durable Lockout Support

-- 1. Add last_failed_login_at to users table for 15-minute inactivity window and lockout reset tracking
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_failed_login_at TIMESTAMPTZ;

-- 2. Create authoritative ip_lockout_records table for IP-level consecutive failure tracking
CREATE TABLE IF NOT EXISTS ip_lockout_records (
    ip_address INET PRIMARY KEY,
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    first_failed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_failed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- 3. Partial index on locked_until for fast pre-auth lockout verification
CREATE INDEX IF NOT EXISTS idx_ip_lockout_locked_until 
ON ip_lockout_records(locked_until) 
WHERE locked_until IS NOT NULL;

