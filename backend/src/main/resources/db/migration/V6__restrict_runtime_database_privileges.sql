-- The migration connection must own the application schema objects. Runtime credentials
-- are deliberately separated and receive only the privileges required by JDBC repositories.
DO $$
DECLARE
    runtime_role_oid OID;
    public_schema_owner TEXT;
BEGIN
    IF current_user <> 'nexofinanti_migrator' THEN
        RAISE EXCEPTION 'Flyway must run as nexofinanti_migrator; current role is %', current_user;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_roles
        WHERE rolname = current_user
          AND rolcanlogin
          AND NOT rolsuper
          AND NOT rolcreatedb
          AND NOT rolcreaterole
          AND NOT rolreplication
          AND NOT rolbypassrls
          AND NOT rolinherit
    ) THEN
        RAISE EXCEPTION 'nexofinanti_migrator must be a non-privileged, non-inheriting login role';
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_auth_members
        WHERE member = (SELECT oid FROM pg_roles WHERE rolname = current_user)
           OR roleid = (SELECT oid FROM pg_roles WHERE rolname = current_user)
    ) THEN
        RAISE EXCEPTION 'nexofinanti_migrator must have no role memberships in either direction';
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_database
        WHERE datname = current_database()
          AND datdba = (SELECT oid FROM pg_roles WHERE rolname = current_user)
    ) THEN
        RAISE EXCEPTION 'nexofinanti_migrator must not own the database';
    END IF;

    SELECT oid INTO runtime_role_oid
    FROM pg_roles
    WHERE rolname = 'nexofinanti_app';

    IF runtime_role_oid IS NULL THEN
        RAISE EXCEPTION 'Required runtime role nexofinanti_app does not exist';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_roles
        WHERE oid = runtime_role_oid
          AND rolcanlogin
          AND NOT rolsuper
          AND NOT rolcreatedb
          AND NOT rolcreaterole
          AND NOT rolreplication
          AND NOT rolbypassrls
          AND NOT rolinherit
    ) THEN
        RAISE EXCEPTION 'nexofinanti_app must be a non-privileged, non-inheriting login role';
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_auth_members
        WHERE member = runtime_role_oid OR roleid = runtime_role_oid
    ) THEN
        RAISE EXCEPTION 'nexofinanti_app must have no role memberships in either direction';
    END IF;

    IF NOT has_database_privilege('nexofinanti_app', current_database(), 'CONNECT')
       OR has_database_privilege('nexofinanti_app', current_database(), 'TEMP')
       OR has_database_privilege('nexofinanti_app', current_database(), 'CREATE')
       OR has_database_privilege(current_user, current_database(), 'TEMP')
       OR has_database_privilege(current_user, current_database(), 'CREATE') THEN
        RAISE EXCEPTION 'Runtime and migration roles must have CONNECT only, without TEMP or CREATE on the database';
    END IF;

    SELECT pg_get_userbyid(nspowner)
    INTO public_schema_owner
    FROM pg_namespace
    WHERE nspname = 'public';

    IF public_schema_owner IS DISTINCT FROM current_user THEN
        RAISE EXCEPTION 'public schema must be owned by nexofinanti_migrator; owner is %', public_schema_owner;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM pg_class c
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'public'
          AND c.relname IN (
              'financial_accounts', 'financial_categories', 'financial_transactions',
              'financial_transfers', 'idempotency_records', 'audit_events', 'flyway_schema_history'
          )
          AND c.relowner <> (SELECT oid FROM pg_roles WHERE rolname = current_user)
    ) THEN
        RAISE EXCEPTION 'All NexoFinanti and Flyway tables must be owned by nexofinanti_migrator';
    END IF;

    IF EXISTS (
        SELECT required.name
        FROM unnest(ARRAY[
            'financial_accounts', 'financial_categories', 'financial_transactions',
            'financial_transfers', 'idempotency_records', 'audit_events', 'flyway_schema_history'
        ]) AS required(name)
        LEFT JOIN pg_class c
          ON c.relnamespace = 'public'::regnamespace
         AND c.relname = required.name
         AND c.relkind = 'r'
        WHERE c.oid IS NULL
    ) THEN
        RAISE EXCEPTION 'One or more required NexoFinanti or Flyway tables are missing';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM pg_proc p
        WHERE p.pronamespace = 'public'::regnamespace
          AND p.proname IN (
              'reject_posted_transaction_mutation', 'reject_audit_event_mutation',
              'reject_financial_transfer_mutation', 'reject_transfer_leg_reversal',
              'enforce_complete_financial_transfer', 'reject_financial_ledger_truncate'
          )
          AND p.proowner <> (SELECT oid FROM pg_roles WHERE rolname = current_user)
    ) THEN
        RAISE EXCEPTION 'All financial trigger functions must be owned by nexofinanti_migrator';
    END IF;

    IF EXISTS (
        SELECT required.name
        FROM unnest(ARRAY[
            'reject_posted_transaction_mutation', 'reject_audit_event_mutation',
            'reject_financial_transfer_mutation', 'reject_transfer_leg_reversal',
            'enforce_complete_financial_transfer', 'reject_financial_ledger_truncate'
        ]) AS required(name)
        LEFT JOIN pg_proc p
          ON p.pronamespace = 'public'::regnamespace
         AND p.proname = required.name
         AND pg_get_function_identity_arguments(p.oid) = ''
        WHERE p.oid IS NULL
    ) THEN
        RAISE EXCEPTION 'One or more required financial trigger functions are missing';
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_class c
        WHERE c.relnamespace = 'public'::regnamespace
          AND c.relowner = runtime_role_oid
    ) OR EXISTS (
        SELECT 1 FROM pg_proc p
        WHERE p.pronamespace = 'public'::regnamespace
          AND p.proowner = runtime_role_oid
    ) OR EXISTS (
        SELECT 1 FROM pg_namespace n
        WHERE n.nspname = 'public' AND n.nspowner = runtime_role_oid
    ) OR EXISTS (
        SELECT 1 FROM pg_database d
        WHERE d.datname = current_database() AND d.datdba = runtime_role_oid
    ) THEN
        RAISE EXCEPTION 'nexofinanti_app must not own database objects';
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_class
        WHERE relnamespace = 'public'::regnamespace AND relkind = 'S'
    ) THEN
        RAISE EXCEPTION 'Unexpected sequences exist in public; review their ownership and privileges explicitly';
    END IF;
END;
$$;

-- Revoke broad/public rights only on the reviewed application and Flyway objects.
REVOKE ALL ON SCHEMA public FROM PUBLIC, nexofinanti_app;
GRANT USAGE ON SCHEMA public TO nexofinanti_app;

REVOKE ALL ON TABLE
    public.financial_accounts,
    public.financial_categories,
    public.financial_transactions,
    public.financial_transfers,
    public.idempotency_records,
    public.audit_events,
    public.flyway_schema_history
FROM PUBLIC, nexofinanti_app;

REVOKE EXECUTE ON FUNCTION public.reject_posted_transaction_mutation() FROM PUBLIC, nexofinanti_app;
REVOKE EXECUTE ON FUNCTION public.reject_audit_event_mutation() FROM PUBLIC, nexofinanti_app;
REVOKE EXECUTE ON FUNCTION public.reject_financial_transfer_mutation() FROM PUBLIC, nexofinanti_app;
REVOKE EXECUTE ON FUNCTION public.reject_transfer_leg_reversal() FROM PUBLIC, nexofinanti_app;
REVOKE EXECUTE ON FUNCTION public.enforce_complete_financial_transfer() FROM PUBLIC, nexofinanti_app;
REVOKE EXECUTE ON FUNCTION public.reject_financial_ledger_truncate() FROM PUBLIC, nexofinanti_app;

GRANT SELECT, INSERT ON TABLE
    public.financial_accounts,
    public.financial_categories,
    public.financial_transactions,
    public.financial_transfers,
    public.idempotency_records
TO nexofinanti_app;

GRANT INSERT ON TABLE public.audit_events TO nexofinanti_app;
GRANT UPDATE (response_type, response_id) ON TABLE public.idempotency_records TO nexofinanti_app;

-- Future trigger functions created by the migration owner must not be executable by PUBLIC.
ALTER DEFAULT PRIVILEGES FOR ROLE nexofinanti_migrator REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;