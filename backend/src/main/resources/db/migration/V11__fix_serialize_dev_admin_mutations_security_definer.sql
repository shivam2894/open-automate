-- ==============================================================================
-- OpenAutomate Migration V11: Security-Definer Elevation for DEV_ADMIN Trigger
-- ==============================================================================
-- V1 created openautomate_system.serialize_dev_admin_mutations() as SECURITY INVOKER
-- while revoking UPDATE on public.platform_bootstrap_state from openautomate_app.
-- Under least-privilege production credentials (openautomate_app), any INSERT/UPDATE
-- /DELETE on public.user_platform_roles or status UPDATE on public.users executes
-- SELECT ... FROM public.platform_bootstrap_state FOR UPDATE and fails with
-- SQLSTATE 42501 unless executed with function owner (openautomate_migrator)
-- privileges and a pinned search_path.
-- ==============================================================================

ALTER FUNCTION openautomate_system.serialize_dev_admin_mutations()
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp;

