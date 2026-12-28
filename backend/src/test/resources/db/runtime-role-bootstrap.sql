CREATE ROLE nexofinanti_migrator
    LOGIN PASSWORD 'test-migration-password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS;

CREATE ROLE nexofinanti_app
    LOGIN PASSWORD 'test-runtime-password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS;

REVOKE CONNECT, TEMPORARY, CREATE ON DATABASE nexofinanti FROM PUBLIC;
REVOKE TEMPORARY, CREATE ON DATABASE nexofinanti FROM nexofinanti_app, nexofinanti_migrator;
GRANT CONNECT ON DATABASE nexofinanti TO nexofinanti_migrator, nexofinanti_app;
ALTER SCHEMA public OWNER TO nexofinanti_migrator;
REVOKE ALL ON SCHEMA public FROM PUBLIC, nexofinanti_app;
GRANT USAGE ON SCHEMA public TO nexofinanti_app;

ALTER ROLE nexofinanti_migrator IN DATABASE nexofinanti
    SET search_path TO public;
ALTER ROLE nexofinanti_app IN DATABASE nexofinanti
    SET search_path TO pg_catalog, public;

ALTER DEFAULT PRIVILEGES FOR ROLE nexofinanti_migrator
    REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;