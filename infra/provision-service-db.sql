\set ON_ERROR_STOP on

-- Run in the application's database as its owner after creating two dedicated login roles.
-- Required psql variables: runtime_role, migration_role.
BEGIN;

SELECT current_database() AS service_db,
       current_database() IN ('product_db', 'inventory_db', 'billing_db')
       AND :'runtime_role' <> :'migration_role'
       AND :'runtime_role' <> current_user
       AND :'migration_role' <> current_user AS service_setup_valid
\gset
\if :service_setup_valid
\else
    \echo 'Use a SuperMarket service database and two distinct roles other than the database administrator.'
    SELECT 1 / 0;
\endif

SELECT count(*) = 2 AS roles_valid
FROM pg_roles
WHERE rolname IN (:'runtime_role', :'migration_role')
  AND rolcanlogin AND NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole
  AND NOT rolreplication AND NOT rolbypassrls
\gset
\if :roles_valid
\else
    \echo 'Create both roles as dedicated login roles without administrative privileges.'
    SELECT 1 / 0;
\endif

REVOKE CONNECT, TEMPORARY ON DATABASE :"service_db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"service_db" TO :"runtime_role", :"migration_role";

REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO :"migration_role";
GRANT USAGE ON SCHEMA public TO :"runtime_role";

ALTER DEFAULT PRIVILEGES FOR ROLE :"migration_role" IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"runtime_role";
ALTER DEFAULT PRIVILEGES FOR ROLE :"migration_role" IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO :"runtime_role";

-- Future business objects get grants above. Keep existing Flyway metadata private.
SELECT format('GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE %I.%I TO %I',
              schemaname, tablename, :'runtime_role')
FROM pg_tables
WHERE schemaname = 'public' AND tableowner = :'migration_role'
  AND tablename <> 'flyway_schema_history'
\gexec

SELECT format('GRANT USAGE, SELECT ON SEQUENCE %I.%I TO %I',
              schemaname, sequencename, :'runtime_role')
FROM pg_sequences
WHERE schemaname = 'public' AND sequenceowner = :'migration_role'
\gexec

SELECT format('REVOKE ALL ON TABLE public.flyway_schema_history FROM %I', :'runtime_role')
WHERE to_regclass('public.flyway_schema_history') IS NOT NULL
\gexec

COMMIT;
