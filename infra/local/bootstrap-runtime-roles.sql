\set ON_ERROR_STOP on
\getenv runtime_role DB_USERNAME
\getenv runtime_password DB_PASSWORD
\getenv migration_role DB_MIGRATION_USERNAME
\getenv migration_password DB_MIGRATION_PASSWORD
\getenv database_name POSTGRES_DB
\getenv bootstrap_password POSTGRES_PASSWORD

SELECT CASE WHEN rolsuper THEN 'true' ELSE 'false' END AS bootstrap_is_superuser
FROM pg_roles
WHERE rolname = current_user
\gset
\if :bootstrap_is_superuser
\else
  \echo 'Bootstrap must run as the PostgreSQL superuser configured by POSTGRES_USER.'
  \quit 3
\endif

SELECT
    CASE WHEN :'runtime_role' = 'nexofinanti_app' THEN 'true' ELSE 'false' END AS runtime_name_valid,
    CASE WHEN :'migration_role' = 'nexofinanti_migrator' THEN 'true' ELSE 'false' END AS migration_name_valid,
    CASE WHEN :'runtime_role' <> :'migration_role' THEN 'true' ELSE 'false' END AS roles_distinct,
    CASE WHEN current_user <> :'runtime_role' AND current_user <> :'migration_role' THEN 'true' ELSE 'false' END AS bootstrap_role_distinct,
    CASE WHEN length(:'runtime_password') >= 48 THEN 'true' ELSE 'false' END AS runtime_password_valid,
    CASE WHEN length(:'migration_password') >= 48 THEN 'true' ELSE 'false' END AS migration_password_valid,
    CASE WHEN :'runtime_password' <> :'migration_password' THEN 'true' ELSE 'false' END AS passwords_distinct,
    CASE WHEN :'runtime_password' <> :'bootstrap_password' THEN 'true' ELSE 'false' END AS runtime_password_distinct_from_admin,
    CASE WHEN :'migration_password' <> :'bootstrap_password' THEN 'true' ELSE 'false' END AS migration_password_distinct_from_admin
\gset

\if :runtime_name_valid
\else
  \echo 'DB_USERNAME must be nexofinanti_app.'
  \quit 3
\endif
\if :migration_name_valid
\else
  \echo 'DB_MIGRATION_USERNAME must be nexofinanti_migrator.'
  \quit 3
\endif
\if :roles_distinct
\else
  \echo 'Runtime and migration roles must be different.'
  \quit 3
\endif
\if :bootstrap_role_distinct
\else
  \echo 'POSTGRES_USER must remain separate from the runtime and migration roles.'
  \quit 3
\endif
\if :runtime_password_valid
\else
  \echo 'Runtime password must contain at least 48 characters.'
  \quit 3
\endif
\if :migration_password_valid
\else
  \echo 'Migration password must contain at least 48 characters.'
  \quit 3
\endif
\if :passwords_distinct
\else
  \echo 'Runtime and migration passwords must differ.'
  \quit 3
\endif
\if :runtime_password_distinct_from_admin
\else
  \echo 'Runtime password must differ from POSTGRES_PASSWORD.'
  \quit 3
\endif
\if :migration_password_distinct_from_admin
\else
  \echo 'Migration password must differ from POSTGRES_PASSWORD.'
  \quit 3
\endif

BEGIN;

SELECT format('CREATE ROLE %I', :'runtime_role')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'runtime_role')
\gexec
SELECT format('CREATE ROLE %I', :'migration_role')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'migration_role')
\gexec

ALTER ROLE :"runtime_role"
    WITH LOGIN PASSWORD :'runtime_password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS;
ALTER ROLE :"migration_role"
    WITH LOGIN PASSWORD :'migration_password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS;

SELECT CASE WHEN EXISTS (
    SELECT 1
    FROM pg_auth_members membership
    WHERE membership.member IN (
        SELECT oid FROM pg_roles WHERE rolname IN (:'runtime_role', :'migration_role')
    )
       OR membership.roleid IN (
        SELECT oid FROM pg_roles WHERE rolname IN (:'runtime_role', :'migration_role')
    )
) THEN 'true' ELSE 'false' END AS has_role_memberships
\gset
\if :has_role_memberships
  \echo 'The runtime or migration role participates in a role membership. Review pg_auth_members before proceeding.'
  \quit 3
\endif

REVOKE CONNECT, TEMPORARY, CREATE ON DATABASE :"database_name" FROM PUBLIC;
REVOKE TEMPORARY, CREATE ON DATABASE :"database_name" FROM :"runtime_role", :"migration_role";
GRANT CONNECT ON DATABASE :"database_name" TO :"runtime_role", :"migration_role";
ALTER SCHEMA public OWNER TO :"migration_role";
REVOKE ALL ON SCHEMA public FROM PUBLIC, :"runtime_role";
GRANT USAGE ON SCHEMA public TO :"runtime_role";

-- Transfer only the known NexoFinanti and Flyway objects; do not reassign unrelated objects.
DO $$
DECLARE
    target_owner CONSTANT name := 'nexofinanti_migrator';
BEGIN
    IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.flyway_schema_history OWNER TO %I', target_owner);
    END IF;
    IF to_regclass('public.financial_accounts') IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.financial_accounts OWNER TO %I', target_owner);
    END IF;
    IF to_regclass('public.financial_categories') IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.financial_categories OWNER TO %I', target_owner);
    END IF;
    IF to_regclass('public.financial_transactions') IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.financial_transactions OWNER TO %I', target_owner);
    END IF;
    IF to_regclass('public.idempotency_records') IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.idempotency_records OWNER TO %I', target_owner);
    END IF;
    IF to_regclass('public.audit_events') IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.audit_events OWNER TO %I', target_owner);
    END IF;
    IF to_regclass('public.financial_transfers') IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.financial_transfers OWNER TO %I', target_owner);
    END IF;

    IF to_regprocedure('public.reject_posted_transaction_mutation()') IS NOT NULL THEN
        EXECUTE format('ALTER FUNCTION public.reject_posted_transaction_mutation() OWNER TO %I', target_owner);
    END IF;
    IF to_regprocedure('public.reject_audit_event_mutation()') IS NOT NULL THEN
        EXECUTE format('ALTER FUNCTION public.reject_audit_event_mutation() OWNER TO %I', target_owner);
    END IF;
    IF to_regprocedure('public.reject_financial_transfer_mutation()') IS NOT NULL THEN
        EXECUTE format('ALTER FUNCTION public.reject_financial_transfer_mutation() OWNER TO %I', target_owner);
    END IF;
    IF to_regprocedure('public.reject_transfer_leg_reversal()') IS NOT NULL THEN
        EXECUTE format('ALTER FUNCTION public.reject_transfer_leg_reversal() OWNER TO %I', target_owner);
    END IF;
    IF to_regprocedure('public.enforce_complete_financial_transfer()') IS NOT NULL THEN
        EXECUTE format('ALTER FUNCTION public.enforce_complete_financial_transfer() OWNER TO %I', target_owner);
    END IF;
    IF to_regprocedure('public.reject_financial_ledger_truncate()') IS NOT NULL THEN
        EXECUTE format('ALTER FUNCTION public.reject_financial_ledger_truncate() OWNER TO %I', target_owner);
    END IF;
    IF to_regprocedure('public.enforce_full_transaction_reversal()') IS NOT NULL THEN
        EXECUTE format('ALTER FUNCTION public.enforce_full_transaction_reversal() OWNER TO %I', target_owner);
    END IF;
END;
$$;

-- Reapply the runtime allowlist when the complete application schema already exists.
SELECT CASE WHEN
    to_regclass('public.financial_accounts') IS NOT NULL
    AND to_regclass('public.financial_categories') IS NOT NULL
    AND to_regclass('public.financial_transactions') IS NOT NULL
    AND to_regclass('public.financial_transfers') IS NOT NULL
    AND to_regclass('public.idempotency_records') IS NOT NULL
    AND to_regclass('public.audit_events') IS NOT NULL
    AND to_regclass('public.flyway_schema_history') IS NOT NULL
    AND to_regprocedure('public.reject_posted_transaction_mutation()') IS NOT NULL
    AND to_regprocedure('public.reject_audit_event_mutation()') IS NOT NULL
    AND to_regprocedure('public.reject_financial_transfer_mutation()') IS NOT NULL
    AND to_regprocedure('public.reject_transfer_leg_reversal()') IS NOT NULL
    AND to_regprocedure('public.enforce_complete_financial_transfer()') IS NOT NULL
    AND to_regprocedure('public.reject_financial_ledger_truncate()') IS NOT NULL
    THEN 'true' ELSE 'false' END AS application_schema_ready
\gset
\if :application_schema_ready
REVOKE ALL ON TABLE
    public.financial_accounts,
    public.financial_categories,
    public.financial_transactions,
    public.financial_transfers,
    public.idempotency_records,
    public.audit_events,
    public.flyway_schema_history
FROM PUBLIC, :"runtime_role";
REVOKE EXECUTE ON FUNCTION public.reject_posted_transaction_mutation() FROM PUBLIC, :"runtime_role";
REVOKE EXECUTE ON FUNCTION public.reject_audit_event_mutation() FROM PUBLIC, :"runtime_role";
REVOKE EXECUTE ON FUNCTION public.reject_financial_transfer_mutation() FROM PUBLIC, :"runtime_role";
REVOKE EXECUTE ON FUNCTION public.reject_transfer_leg_reversal() FROM PUBLIC, :"runtime_role";
REVOKE EXECUTE ON FUNCTION public.enforce_complete_financial_transfer() FROM PUBLIC, :"runtime_role";
REVOKE EXECUTE ON FUNCTION public.reject_financial_ledger_truncate() FROM PUBLIC, :"runtime_role";
SELECT CASE WHEN to_regprocedure('public.enforce_full_transaction_reversal()') IS NOT NULL
    THEN 'true' ELSE 'false' END AS reversal_function_exists
\gset
\if :reversal_function_exists
REVOKE EXECUTE ON FUNCTION public.enforce_full_transaction_reversal() FROM PUBLIC, :"runtime_role";
\endif
GRANT SELECT, INSERT ON TABLE
    public.financial_accounts,
    public.financial_categories,
    public.financial_transactions,
    public.financial_transfers,
    public.idempotency_records
TO :"runtime_role";
GRANT INSERT ON TABLE public.audit_events TO :"runtime_role";
GRANT UPDATE (response_type, response_id) ON TABLE public.idempotency_records TO :"runtime_role";
\endif

ALTER ROLE :"runtime_role" IN DATABASE :"database_name"
    SET search_path TO pg_catalog, public;
ALTER ROLE :"migration_role" IN DATABASE :"database_name"
    SET search_path TO public;
ALTER DEFAULT PRIVILEGES FOR ROLE :"migration_role"
    REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;

COMMIT;
SELECT 'NEXOFINANTI_DATABASE_ROLES_BOOTSTRAPPED' AS result;