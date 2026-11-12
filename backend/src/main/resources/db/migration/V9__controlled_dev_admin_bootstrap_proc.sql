-- ==============================================================================
-- OpenAutomate Migration V9: Controlled Initial ROLE_DEV_ADMIN Bootstrap Procedures
-- ==============================================================================
-- Preserves V1's REVOKE UPDATE, DELETE ON public.platform_bootstrap_state FROM openautomate_app
-- while providing tightly-scoped, single-use SECURITY DEFINER stored procedures owned
-- by openautomate_admin and adhering strictly to check_dev_admin_invariants().
-- ==============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_admin') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.platform_bootstrap_state TO openautomate_admin;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.users TO openautomate_admin;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_platform_roles TO openautomate_admin;
        GRANT SELECT, INSERT ON public.dev_admin_transfer_history TO openautomate_admin;
        GRANT SELECT, INSERT ON public.security_audit_events TO openautomate_admin;
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO openautomate_admin;
    END IF;
END $$;

CREATE OR REPLACE PROCEDURE openautomate_system.issue_bootstrap_token(
    p_token_hash VARCHAR(255),
    p_client_ip VARCHAR(45),
    p_user_agent VARCHAR(512)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
    v_token_status VARCHAR(32);
BEGIN
    IF p_token_hash IS NULL OR length(trim(p_token_hash)) = 0 THEN
        RAISE EXCEPTION 'Bootstrap token hash cannot be empty'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    INSERT INTO public.platform_bootstrap_state (id, is_bootstrapped, token_status, created_at)
    VALUES ('GLOBAL_PLATFORM_STATE', FALSE, 'UNPROVISIONED', clock_timestamp())
    ON CONFLICT (id) DO NOTHING;

    SELECT is_bootstrapped, token_status
    INTO v_is_bootstrapped, v_token_status
    FROM public.platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE'
    FOR UPDATE;

    IF v_is_bootstrapped THEN
        RAISE EXCEPTION 'Platform is already bootstrapped. Token generation prohibited.'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF v_token_status = 'ISSUED' THEN
        RAISE EXCEPTION 'A bootstrap token is already active. Revoke it before issuing a new one.'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    UPDATE public.platform_bootstrap_state
    SET bootstrap_token_hash = p_token_hash,
        token_status = 'ISSUED',
        token_issued_at = clock_timestamp(),
        client_ip = p_client_ip,
        user_agent = p_user_agent
    WHERE id = 'GLOBAL_PLATFORM_STATE';
END;
$$;

CREATE OR REPLACE PROCEDURE openautomate_system.revoke_bootstrap_token(
    p_reason TEXT,
    p_client_ip VARCHAR(45)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
BEGIN
    SELECT is_bootstrapped INTO v_is_bootstrapped
    FROM public.platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE'
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Bootstrap state anchor missing'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF v_is_bootstrapped THEN
        RAISE EXCEPTION 'Cannot revoke bootstrap token: platform is already bootstrapped'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    UPDATE public.platform_bootstrap_state
    SET token_status = 'REVOKED',
        bootstrap_token_hash = NULL
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    INSERT INTO public.security_audit_events (
        event_type, actor_user_id, actor_username, target_resource, target_id,
        client_ip, description, created_at
    ) VALUES (
        'BOOTSTRAP_TOKEN_REVOKED',
        NULL,
        'system:bootstrap',
        'platform_bootstrap_state',
        'GLOBAL_PLATFORM_STATE',
        NULLIF(trim(COALESCE(p_client_ip, '')), ''),
        'Revoked bootstrap token: ' || COALESCE(p_reason, 'Administrative revocation'),
        clock_timestamp()
    );
END;
$$;

CREATE OR REPLACE PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(
    p_target_user_id UUID,
    p_expected_token_hash VARCHAR(255),
    p_require_issued_token BOOLEAN,
    p_actor_username VARCHAR(255),
    p_client_ip VARCHAR(45),
    p_user_agent VARCHAR(512)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
    v_token_status VARCHAR(32);
    v_stored_hash VARCHAR(255);
    v_existing_dev_admin INT;
    v_user_status VARCHAR(32);
    v_user_email VARCHAR(255);
    v_effective_ip VARCHAR(45);
    v_effective_actor VARCHAR(255);
BEGIN
    IF p_target_user_id IS NULL THEN
        RAISE EXCEPTION 'Target user_id must be provided for DEV_ADMIN bootstrap'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    INSERT INTO public.platform_bootstrap_state (id, is_bootstrapped, token_status, created_at)
    VALUES ('GLOBAL_PLATFORM_STATE', FALSE, 'UNPROVISIONED', clock_timestamp())
    ON CONFLICT (id) DO NOTHING;

    -- Lock Order Step 1: platform_bootstrap_state
    SELECT is_bootstrapped, token_status, bootstrap_token_hash
    INTO v_is_bootstrapped, v_token_status, v_stored_hash
    FROM public.platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE'
    FOR UPDATE;

    IF v_is_bootstrapped THEN
        RAISE EXCEPTION 'Platform is already bootstrapped'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    SELECT COUNT(*) INTO v_existing_dev_admin
    FROM public.user_platform_roles
    WHERE role = 'ROLE_DEV_ADMIN';

    IF v_existing_dev_admin > 0 THEN
        RAISE EXCEPTION 'Platform already has an active ROLE_DEV_ADMIN holder'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF p_require_issued_token THEN
        IF v_token_status != 'ISSUED' THEN
            RAISE EXCEPTION 'No active bootstrap token available (status=%)', v_token_status
                USING ERRCODE = 'object_not_in_prerequisite_state';
        END IF;
        IF p_expected_token_hash IS NULL OR lower(trim(p_expected_token_hash)) != lower(trim(COALESCE(v_stored_hash, ''))) THEN
            RAISE EXCEPTION 'Invalid bootstrap token'
                USING ERRCODE = 'invalid_parameter_value';
        END IF;
    ELSE
        IF v_token_status = 'ISSUED' THEN
            RAISE EXCEPTION 'An interactive bootstrap token is active; consume or revoke it first'
                USING ERRCODE = 'object_not_in_prerequisite_state';
        END IF;
    END IF;

    -- Lock Order Step 2: users
    SELECT status, email INTO v_user_status, v_user_email
    FROM public.users
    WHERE id = p_target_user_id
    FOR UPDATE;

    IF NOT FOUND OR v_user_status != 'ACTIVE' THEN
        RAISE EXCEPTION 'Target user (%) is missing or not ACTIVE (status: %)', p_target_user_id, v_user_status
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    -- Lock Order Step 3: user_platform_roles
    PERFORM 1 FROM public.user_platform_roles
    WHERE user_id = p_target_user_id
    ORDER BY user_id ASC, role ASC
    FOR UPDATE;

    INSERT INTO public.user_platform_roles (user_id, role, assigned_at)
    VALUES (p_target_user_id, 'ROLE_DEV_ADMIN', clock_timestamp())
    ON CONFLICT (user_id, role) DO NOTHING;

    INSERT INTO public.user_platform_roles (user_id, role, assigned_at)
    VALUES (p_target_user_id, 'ROLE_ADMIN', clock_timestamp())
    ON CONFLICT (user_id, role) DO NOTHING;

    INSERT INTO public.user_platform_roles (user_id, role, assigned_at)
    VALUES (p_target_user_id, 'ROLE_USER', clock_timestamp())
    ON CONFLICT (user_id, role) DO NOTHING;

    UPDATE public.platform_bootstrap_state
    SET is_bootstrapped = TRUE,
        dev_admin_user_id = p_target_user_id,
        token_status = 'CONSUMED',
        bootstrap_token_hash = NULL,
        bootstrapped_at = clock_timestamp(),
        client_ip = p_client_ip,
        user_agent = p_user_agent
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    v_effective_actor := COALESCE(NULLIF(trim(COALESCE(p_actor_username, '')), ''), v_user_email);
    v_effective_ip := COALESCE(NULLIF(trim(COALESCE(p_client_ip, '')), ''), '127.0.0.1');

    INSERT INTO public.security_audit_events (
        event_type, actor_user_id, actor_username, target_resource, target_id,
        client_ip, description, created_at
    ) VALUES (
        'PLATFORM_BOOTSTRAP_SUCCESS',
        p_target_user_id,
        v_effective_actor,
        'users',
        p_target_user_id::text,
        v_effective_ip,
        'Initial platform deployment bootstrap complete. DEV_ADMIN assigned to ' || v_user_email,
        clock_timestamp()
    );
END;
$$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_admin') THEN
        ALTER PROCEDURE openautomate_system.issue_bootstrap_token(VARCHAR, VARCHAR, VARCHAR) OWNER TO openautomate_admin;
        ALTER PROCEDURE openautomate_system.revoke_bootstrap_token(TEXT, VARCHAR) OWNER TO openautomate_admin;
        ALTER PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(UUID, VARCHAR, BOOLEAN, VARCHAR, VARCHAR, VARCHAR) OWNER TO openautomate_admin;
    END IF;

    REVOKE ALL ON PROCEDURE openautomate_system.issue_bootstrap_token(VARCHAR, VARCHAR, VARCHAR) FROM PUBLIC;
    REVOKE ALL ON PROCEDURE openautomate_system.revoke_bootstrap_token(TEXT, VARCHAR) FROM PUBLIC;
    REVOKE ALL ON PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(UUID, VARCHAR, BOOLEAN, VARCHAR, VARCHAR, VARCHAR) FROM PUBLIC;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_app') THEN
        GRANT EXECUTE ON PROCEDURE openautomate_system.issue_bootstrap_token(VARCHAR, VARCHAR, VARCHAR) TO openautomate_app;
        GRANT EXECUTE ON PROCEDURE openautomate_system.revoke_bootstrap_token(TEXT, VARCHAR) TO openautomate_app;
        GRANT EXECUTE ON PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(UUID, VARCHAR, BOOLEAN, VARCHAR, VARCHAR, VARCHAR) TO openautomate_app;
    END IF;
END $$;

