#!/usr/bin/env bash
set -euo pipefail

# Initialize PostgreSQL extensions, isolated schemas (core, ai), and least-privilege roles.
# Executed once by PostgreSQL docker-entrypoint-initdb.d on fresh volume initialization.
# Uses psql -v variables + set_config + format(%I/%L) so passwords with quotes or special chars are handled safely.

psql -v ON_ERROR_STOP=1 \
  --username "${POSTGRES_USER}" \
  --dbname "${POSTGRES_DB}" \
  -v core_migrator_user="${NOVA_CORE_MIGRATOR_USER}" \
  -v core_migrator_pass="${NOVA_CORE_MIGRATOR_PASSWORD}" \
  -v core_app_user="${NOVA_CORE_APP_USER}" \
  -v core_app_pass="${NOVA_CORE_APP_PASSWORD}" \
  -v ai_migrator_user="${NOVA_AI_MIGRATOR_USER}" \
  -v ai_migrator_pass="${NOVA_AI_MIGRATOR_PASSWORD}" \
  -v ai_app_user="${NOVA_AI_APP_USER}" \
  -v ai_app_pass="${NOVA_AI_APP_PASSWORD}" <<'EOSQL'
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Create isolated schemas
CREATE SCHEMA IF NOT EXISTS core;
CREATE SCHEMA IF NOT EXISTS ai;

-- 2. Revoke public cross-access
REVOKE ALL ON SCHEMA public FROM PUBLIC;
REVOKE ALL ON SCHEMA core FROM PUBLIC;
REVOKE ALL ON SCHEMA ai FROM PUBLIC;

-- 3. Bind psql variables safely via session settings (properly escaped by psql :'var')
SELECT set_config('nova.core_migrator_user', :'core_migrator_user', false);
SELECT set_config('nova.core_migrator_pass', :'core_migrator_pass', false);
SELECT set_config('nova.core_app_user', :'core_app_user', false);
SELECT set_config('nova.core_app_pass', :'core_app_pass', false);
SELECT set_config('nova.ai_migrator_user', :'ai_migrator_user', false);
SELECT set_config('nova.ai_migrator_pass', :'ai_migrator_pass', false);
SELECT set_config('nova.ai_app_user', :'ai_app_user', false);
SELECT set_config('nova.ai_app_pass', :'ai_app_pass', false);

-- 4. Create least-privilege roles & grant schema ownership/privileges using format(%I, %L)
DO $$
DECLARE
  v_core_migrator_user text := current_setting('nova.core_migrator_user');
  v_core_migrator_pass text := current_setting('nova.core_migrator_pass');
  v_core_app_user      text := current_setting('nova.core_app_user');
  v_core_app_pass      text := current_setting('nova.core_app_pass');
  v_ai_migrator_user   text := current_setting('nova.ai_migrator_user');
  v_ai_migrator_pass   text := current_setting('nova.ai_migrator_pass');
  v_ai_app_user        text := current_setting('nova.ai_app_user');
  v_ai_app_pass        text := current_setting('nova.ai_app_pass');
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_core_migrator_user) THEN
    EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE', v_core_migrator_user, v_core_migrator_pass);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_core_app_user) THEN
    EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE', v_core_app_user, v_core_app_pass);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_ai_migrator_user) THEN
    EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE', v_ai_migrator_user, v_ai_migrator_pass);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_ai_app_user) THEN
    EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE', v_ai_app_user, v_ai_app_pass);
  END IF;

  -- Schema ownership and usage
  EXECUTE format('ALTER SCHEMA core OWNER TO %I', v_core_migrator_user);
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA core TO %I', v_core_migrator_user);
  EXECUTE format('GRANT USAGE ON SCHEMA core TO %I', v_core_app_user);

  EXECUTE format('ALTER SCHEMA ai OWNER TO %I', v_ai_migrator_user);
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA ai TO %I', v_ai_migrator_user);
  EXECUTE format('GRANT USAGE ON SCHEMA ai TO %I', v_ai_app_user);

  -- Allow reading pgvector operators/types in public extension schema without CREATE privilege
  EXECUTE format('GRANT USAGE ON SCHEMA public TO %I, %I', v_ai_migrator_user, v_ai_app_user);

  -- Default privileges for future tables/sequences created by migrators
  EXECUTE format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA core GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I', v_core_migrator_user, v_core_app_user);
  EXECUTE format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA core GRANT USAGE, SELECT ON SEQUENCES TO %I', v_core_migrator_user, v_core_app_user);

  EXECUTE format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA ai GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I', v_ai_migrator_user, v_ai_app_user);
  EXECUTE format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA ai GRANT USAGE, SELECT ON SEQUENCES TO %I', v_ai_migrator_user, v_ai_app_user);

  -- Lock default search_path per role
  EXECUTE format('ALTER ROLE %I SET search_path = core', v_core_migrator_user);
  EXECUTE format('ALTER ROLE %I SET search_path = core', v_core_app_user);
  EXECUTE format('ALTER ROLE %I SET search_path = ai, public', v_ai_migrator_user);
  EXECUTE format('ALTER ROLE %I SET search_path = ai, public', v_ai_app_user);
END
$$;

-- Clear temporary session settings
SELECT set_config('nova.core_migrator_pass', '', false);
SELECT set_config('nova.core_app_pass', '', false);
SELECT set_config('nova.ai_migrator_pass', '', false);
SELECT set_config('nova.ai_app_pass', '', false);
EOSQL
