-- ============================================================================
-- OpenAutomate Flyway Migration: V2__service_accounts_and_api_tokens.sql
-- Purpose: Stage 8E12 Service Accounts, API Tokens, and Ownership Hardening
-- ============================================================================

-- STEP 1: Pre-Migration Invariant Validation (DO Block)
-- Executed BEFORE ANY DDL statements. Fails fast without modifying schema if any legacy inconsistencies exist.
DO $$
DECLARE
    v_inconsistent_count INT;
    v_err_details TEXT;
BEGIN
    WITH owner_memberships AS (
        SELECT project_id, user_id, role, COUNT(*) OVER (PARTITION BY project_id) AS owner_count
        FROM project_memberships
        WHERE role = 'OWNER'
    ),
    anomalies AS (
        SELECT 
            COALESCE(p.id, om.project_id) AS project_id,
            p.name AS project_name,
            p.owner_id AS projects_owner_id,
            om.user_id AS membership_owner_id,
            om.owner_count,
            u.status AS owner_user_status,
            CASE
                WHEN p.id IS NULL THEN 'ORPHANED_OWNER_MEMBERSHIP'
                WHEN om.user_id IS NULL THEN 'MISSING_OWNER_MEMBERSHIP'
                WHEN om.owner_count > 1 THEN 'MULTIPLE_OWNER_MEMBERSHIPS'
                WHEN p.owner_id <> om.user_id THEN 'OWNER_MISMATCH'
                WHEN u.id IS NULL THEN 'NONEXISTENT_DESIGNATED_OWNER'
                WHEN u.status IS NULL OR u.status <> 'ACTIVE' THEN 'INACTIVE_DESIGNATED_OWNER'
                ELSE 'UNKNOWN_ANOMALY'
            END AS violation_type
        FROM projects p
        FULL OUTER JOIN owner_memberships om ON p.id = om.project_id
        LEFT JOIN users u ON p.owner_id = u.id
        WHERE p.id IS NULL 
           OR om.user_id IS NULL 
           OR om.owner_count > 1 
           OR p.owner_id <> om.user_id
           OR u.id IS NULL
           OR u.status IS NULL
           OR u.status <> 'ACTIVE'
    )
    SELECT COUNT(*), string_agg(format('Project %s (%s): %s', project_id, COALESCE(project_name, 'NO_PROJECT_ROW'), violation_type), '; ')
    INTO v_inconsistent_count, v_err_details
    FROM anomalies;

    IF v_inconsistent_count > 0 THEN
        RAISE EXCEPTION 'V2 Pre-Migration Abort: Found % ownership invariant violation(s). Inconsistent rows: [%]. Migration cancelled before any schema modifications. Zero DDL executed. Resolve discrepancies before migrating.',
            v_inconsistent_count, v_err_details;
    END IF;
END $$;

-- STEP 2: Create Service Accounts Table (Project-Scoped Machine Identities)
CREATE TABLE service_accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    role VARCHAR(32) NOT NULL DEFAULT 'MAINTAINER',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_project_service_account_name UNIQUE (project_id, name),
    CONSTRAINT chk_service_account_role CHECK (role IN ('MAINTAINER', 'VIEWER')),
    CONSTRAINT chk_service_account_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'REVOKED'))
);

CREATE INDEX idx_service_accounts_project ON service_accounts (project_id);
CREATE INDEX idx_service_accounts_status ON service_accounts (status);

-- STEP 3: Create API Tokens Table (Cryptographic Credential Store)
CREATE TABLE api_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    key_id VARCHAR(16) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    token_type VARCHAR(32) NOT NULL, -- 'SERVICE_ACCOUNT' or 'PERSONAL_ACCESS'
    service_account_id UUID NULL REFERENCES service_accounts(id) ON DELETE CASCADE,
    user_id UUID NULL REFERENCES users(id) ON DELETE CASCADE,
    scopes VARCHAR(255) NULL,        -- Comma-delimited granular permission scopes
    expires_at TIMESTAMP WITH TIME ZONE NULL,
    last_used_at TIMESTAMP WITH TIME ZONE NULL,
    revoked_at TIMESTAMP WITH TIME ZONE NULL,
    rotation_successor_id UUID NULL REFERENCES api_tokens(id) ON DELETE SET NULL,
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_api_tokens_key_id UNIQUE (key_id),
    CONSTRAINT uq_api_tokens_hash UNIQUE (token_hash),
    CONSTRAINT chk_api_token_identity CHECK (
        (token_type = 'SERVICE_ACCOUNT' AND service_account_id IS NOT NULL AND user_id IS NULL) OR
        (token_type = 'PERSONAL_ACCESS' AND user_id IS NOT NULL AND service_account_id IS NULL)
    ),
    CONSTRAINT chk_api_token_type CHECK (token_type IN ('SERVICE_ACCOUNT', 'PERSONAL_ACCESS'))
);

CREATE INDEX idx_api_tokens_lookup ON api_tokens (key_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_api_tokens_sa ON api_tokens (service_account_id);
CREATE INDEX idx_api_tokens_user ON api_tokens (user_id);

-- STEP 4: Audit Table Enhancement: Attribution for Service Accounts
ALTER TABLE security_audit_events 
    ADD COLUMN service_account_id UUID NULL REFERENCES service_accounts(id) ON DELETE SET NULL;

CREATE INDEX idx_security_audit_sa ON security_audit_events (service_account_id);

-- STEP 5: Create Single Owner Partial Unique Index (Immediate, non-deferrable in PostgreSQL)
CREATE UNIQUE INDEX uq_project_single_owner 
    ON project_memberships (project_id) 
    WHERE role = 'OWNER';

-- STEP 6: Add Deferrable Composite Foreign Key
-- Note: References existing CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id) from V1
ALTER TABLE projects
    ADD CONSTRAINT fk_projects_owner_membership
    FOREIGN KEY (id, owner_id)
    REFERENCES project_memberships (project_id, user_id)
    DEFERRABLE INITIALLY DEFERRED;

-- STEP 7: Create Trigger Functions
CREATE OR REPLACE FUNCTION fn_verify_project_owner_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    -- Guard: If the project was deleted in the same transaction prior to commit,
    -- or if a subsequent update in the same transaction superseded this owner assignment,
    -- this queued deferred trigger event is obsolete and must not fail on non-existent rows.
    IF NOT EXISTS (
        SELECT 1 FROM projects 
        WHERE id = NEW.id 
          AND owner_id = NEW.owner_id
    ) THEN
        RETURN NEW;
    END IF;

    -- Verify projects.owner_id has role = 'OWNER' in project_memberships
    IF NOT EXISTS (
        SELECT 1 FROM project_memberships 
        WHERE project_id = NEW.id 
          AND user_id = NEW.owner_id 
          AND role = 'OWNER'
    ) THEN
        RAISE EXCEPTION 'Ownership invariant violation on project %: projects.owner_id (%) must have role = OWNER in project_memberships', 
            NEW.id, NEW.owner_id;
    END IF;

    -- Verify designated owner is ACTIVE
    IF NOT EXISTS (
        SELECT 1 FROM users 
        WHERE id = NEW.owner_id 
          AND status = 'ACTIVE'
    ) THEN
        RAISE EXCEPTION 'Ownership invariant violation on project %: designated owner % must have status = ACTIVE in users',
            NEW.id, NEW.owner_id;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION fn_verify_membership_owner_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    -- Validate OLD.project_id if applicable (DELETE, or UPDATE modifying project_id or role)
    IF TG_OP IN ('DELETE', 'UPDATE') AND OLD.project_id IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM projects WHERE id = OLD.project_id) THEN
            IF NOT EXISTS (
                SELECT 1 
                FROM projects p
                JOIN project_memberships m ON p.id = m.project_id AND m.role = 'OWNER'
                JOIN users u ON p.owner_id = u.id AND u.status = 'ACTIVE'
                WHERE p.id = OLD.project_id 
                  AND p.owner_id = m.user_id
            ) THEN
                RAISE EXCEPTION 'Ownership invariant violation on project_memberships for project %: project must retain an active OWNER membership matching projects.owner_id',
                    OLD.project_id;
            END IF;
        END IF;
    END IF;

    -- Validate NEW.project_id if applicable (INSERT, or UPDATE)
    IF TG_OP IN ('INSERT', 'UPDATE') AND NEW.project_id IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM projects WHERE id = NEW.project_id) THEN
            IF NOT EXISTS (
                SELECT 1 
                FROM projects p
                JOIN project_memberships m ON p.id = m.project_id AND m.role = 'OWNER'
                JOIN users u ON p.owner_id = u.id AND u.status = 'ACTIVE'
                WHERE p.id = NEW.project_id 
                  AND p.owner_id = m.user_id
            ) THEN
                RAISE EXCEPTION 'Ownership invariant violation on project_memberships for project %: project must have an active OWNER membership matching projects.owner_id',
                    NEW.project_id;
            END IF;
        END IF;
    END IF;

    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION fn_verify_user_owner_status_integrity() 
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.status IN ('SUSPENDED', 'DEACTIVATED') THEN
        IF EXISTS (
            SELECT 1 FROM projects WHERE owner_id = NEW.id
        ) THEN
            RAISE EXCEPTION 'User lifecycle invariant violation: user % cannot be transitioned to status % while designated as owner of one or more projects. Transfer project ownership first.',
                NEW.id, NEW.status;
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- STEP 8: Create Deferrable Constraint Triggers
CREATE CONSTRAINT TRIGGER trg_verify_project_owner_integrity
    AFTER INSERT OR UPDATE OF id, owner_id ON projects
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_project_owner_integrity();

CREATE CONSTRAINT TRIGGER trg_verify_membership_owner_integrity
    AFTER INSERT OR UPDATE OF role, user_id, project_id OR DELETE ON project_memberships
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_membership_owner_integrity();

CREATE CONSTRAINT TRIGGER trg_verify_user_owner_status_integrity
    AFTER UPDATE OF status ON users
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION fn_verify_user_owner_status_integrity();
