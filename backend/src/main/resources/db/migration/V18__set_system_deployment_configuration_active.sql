-- ==============================================================================
-- OpenAutomate Phase 11: Set System Deployment Capacity to Active Provisioned State
-- V18__set_system_deployment_configuration_active.sql
-- ==============================================================================

UPDATE public.system_deployment_configuration
SET lifecycle_state = 'ACTIVE',
    desired_workers = 3,
    updated_at = clock_timestamp(),
    updated_by = 'FLYWAY_MIGRATION'
WHERE id = 1;
