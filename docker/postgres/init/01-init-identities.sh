#!/usr/bin/env bash
# ==============================================================================
# OpenAutomate — PostgreSQL 18.3 Least-Privilege Role & Schema Initialization
# Mounted at: /docker-entrypoint-initdb.d/01-init-identities.sh
# Runs once as POSTGRES_USER during fresh cluster initialization; idempotent
# when executed manually against an existing database.
# ==============================================================================
set -euo pipefail

: "${POSTGRES_DB:?POSTGRES_DB must be set}"
: "${POSTGRES_USER:?POSTGRES_USER must be set}"
: "${POSTGRES_MIGRATOR_PASSWORD:?POSTGRES_MIGRATOR_PASSWORD must be set}"
: "${POSTGRES_APP_PASSWORD:?POSTGRES_APP_PASSWORD must be set}"
: "${POSTGRES_EXPORTER_PASSWORD:?POSTGRES_EXPORTER_PASSWORD must be set}"

echo "[postgres-init] Initializing OpenAutomate PostgreSQL roles and least-privilege grants in database '${POSTGRES_DB}'..."

psql -v ON_ERROR_STOP=1 \
     -q \
     --username "${POSTGRES_USER}" \
     --dbname "${POSTGRES_DB}" \
     --set=db_name="${POSTGRES_DB}" \
     --set=migrator_pw="${POSTGRES_MIGRATOR_PASSWORD}" \
     --set=app_pw="${POSTGRES_APP_PASSWORD}" \
     --set=exporter_pw="${POSTGRES_EXPORTER_PASSWORD}" <<'EOSQL'
\o /dev/null
SELECT set_config('openautomate.db_name', :'db_name', false);
SELECT set_config('openautomate.migrator_pw', :'migrator_pw', false);
SELECT set_config('openautomate.app_pw', :'app_pw', false);
SELECT set_config('openautomate.exporter_pw', :'exporter_pw', false);
\o

DO $$
DECLARE
    v_db text := current_setting('openautomate.db_name');
    v_migrator_pw text := current_setting('openautomate.migrator_pw');
    v_app_pw text := current_setting('openautomate.app_pw');
    v_exporter_pw text := current_setting('openautomate.exporter_pw');
BEGIN
    IF length(trim(v_migrator_pw)) = 0 OR length(trim(v_app_pw)) = 0 OR length(trim(v_exporter_pw)) = 0 THEN
        RAISE EXCEPTION 'PostgreSQL initialization aborted: empty role password supplied.';
    END IF;

    -- 1. Non-login governance roles referenced by V1 migrations
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_admin') THEN
        CREATE ROLE openautomate_admin NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_recovery') THEN
        CREATE ROLE openautomate_recovery NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
    END IF;

    -- 2. Flyway schema migration owner role (non-superuser, non-cluster-admin)
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_migrator') THEN
        EXECUTE format(
            'CREATE ROLE openautomate_migrator WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE INHERIT PASSWORD %L',
            v_migrator_pw
        );
    ELSE
        EXECUTE format('ALTER ROLE openautomate_migrator WITH LOGIN PASSWORD %L', v_migrator_pw);
    END IF;

    -- Allow openautomate_migrator to set procedure ownership to openautomate_admin in V1
    GRANT openautomate_admin TO openautomate_migrator WITH SET TRUE;

    -- 3. Runtime application role (strictly DML-only; DDL/CREATE prohibited)
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_app') THEN
        EXECUTE format(
            'CREATE ROLE openautomate_app WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT PASSWORD %L',
            v_app_pw
        );
    ELSE
        EXECUTE format('ALTER ROLE openautomate_app WITH LOGIN PASSWORD %L', v_app_pw);
    END IF;

    -- 4. Read-only Prometheus PostgreSQL Exporter role
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_exporter') THEN
        EXECUTE format(
            'CREATE ROLE openautomate_exporter WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L',
            v_exporter_pw
        );
    ELSE
        EXECUTE format('ALTER ROLE openautomate_exporter WITH LOGIN PASSWORD %L', v_exporter_pw);
    END IF;

    GRANT pg_monitor TO openautomate_exporter;

    -- 5. Database-level privileges (CREATE on DB needed for openautomate_migrator CREATE SCHEMA IF NOT EXISTS)
    EXECUTE format('GRANT CONNECT, CREATE, TEMP ON DATABASE %I TO openautomate_migrator', v_db);
    EXECUTE format('GRANT CONNECT, TEMP ON DATABASE %I TO openautomate_app', v_db);
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO openautomate_exporter', v_db);
END $$;

-- Clear sensitive password session settings silently
\o /dev/null
SELECT set_config('openautomate.migrator_pw', '', false);
SELECT set_config('openautomate.app_pw', '', false);
SELECT set_config('openautomate.exporter_pw', '', false);
\o

-- Ensure pgcrypto is installed by superuser prior to non-superuser Flyway execution
CREATE EXTENSION IF NOT EXISTS pgcrypto SCHEMA public;

-- Schema creation & least-privilege ownership
CREATE SCHEMA IF NOT EXISTS openautomate_system AUTHORIZATION openautomate_migrator;
ALTER SCHEMA public OWNER TO openautomate_migrator;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT ALL ON SCHEMA public TO openautomate_migrator;
GRANT USAGE ON SCHEMA public TO openautomate_app, openautomate_admin, openautomate_recovery, openautomate_exporter;

REVOKE ALL ON SCHEMA openautomate_system FROM PUBLIC;
GRANT ALL ON SCHEMA openautomate_system TO openautomate_migrator;
GRANT USAGE, CREATE ON SCHEMA openautomate_system TO openautomate_admin;
GRANT USAGE ON SCHEMA openautomate_system TO openautomate_app, openautomate_recovery;

-- Default privileges for objects created by openautomate_migrator (V1-V9+):
-- Note: V1 explicitly revokes UPDATE/DELETE on sensitive tables from openautomate_app afterwards.
ALTER DEFAULT PRIVILEGES FOR ROLE openautomate_migrator IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO openautomate_app, openautomate_admin;
ALTER DEFAULT PRIVILEGES FOR ROLE openautomate_migrator IN SCHEMA public
    GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO openautomate_app, openautomate_admin;
ALTER DEFAULT PRIVILEGES FOR ROLE openautomate_migrator IN SCHEMA openautomate_system
    GRANT EXECUTE ON FUNCTIONS TO openautomate_app, openautomate_admin;
EOSQL

echo "[postgres-init] OpenAutomate PostgreSQL roles and grants configured successfully."

