-- ==============================================================================
-- OpenAutomate Phase 07: System Deployment Configuration & Capacity Authority
-- V4__phase_07_system_deployment_configuration.sql
-- ==============================================================================

CREATE TABLE IF NOT EXISTS public.system_deployment_configuration (
    id INT PRIMARY KEY DEFAULT 1,
    lifecycle_state VARCHAR(32) NOT NULL DEFAULT 'UNPROVISIONED',
    desired_workers INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_by VARCHAR(128) NOT NULL DEFAULT 'SYSTEM',
    CONSTRAINT ck_system_deployment_configuration_single_row CHECK (id = 1),
    CONSTRAINT ck_system_deployment_configuration_lifecycle_state CHECK (
        lifecycle_state IN ('UNPROVISIONED', 'ACTIVE', 'DRAINING', 'DECOMMISSIONED')
    ),
    CONSTRAINT ck_system_deployment_configuration_desired_workers CHECK (
        desired_workers >= 0
    )
);

-- Seed authoritative single row id=1
INSERT INTO public.system_deployment_configuration (id, lifecycle_state, desired_workers, updated_at, updated_by)
VALUES (1, 'UNPROVISIONED', 0, clock_timestamp(), 'SYSTEM')
ON CONFLICT (id) DO NOTHING;

