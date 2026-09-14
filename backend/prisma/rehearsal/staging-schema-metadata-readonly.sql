-- READ-ONLY schema metadata request for Neon pr5-staging only.
-- Run in the Neon SQL editor while the pr5-staging branch is selected.
-- This reads catalog/definition metadata only. It does not query Ride Boss
-- customer, payment, UTR, token, credential, or other application rows.

SELECT current_database() AS database_name,
       current_schema() AS current_schema,
       current_setting('search_path') AS search_path,
       current_setting('server_version') AS postgres_version;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public'
ORDER BY table_name;

SELECT table_name,
       ordinal_position,
       column_name,
       data_type,
       udt_name,
       is_nullable,
       column_default
FROM information_schema.columns
WHERE table_schema = 'public'
ORDER BY table_name, ordinal_position;

SELECT n.nspname AS schema_name,
       c.relname AS table_name,
       con.conname AS constraint_name,
       con.contype AS constraint_type,
       pg_get_constraintdef(con.oid, true) AS constraint_definition
FROM pg_constraint con
JOIN pg_class c ON c.oid = con.conrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
ORDER BY c.relname, con.conname;

SELECT schemaname,
       tablename,
       indexname,
       indexdef
FROM pg_indexes
WHERE schemaname = 'public'
ORDER BY tablename, indexname;

SELECT to_regclass('public._prisma_migrations') IS NOT NULL AS prisma_migrations_table_exists;

-- If Prisma migration history exists, emit only migration metadata as SQL
-- notices. Dynamic SQL prevents this consolidated script from failing when
-- the table does not exist. This block performs no INSERT/UPDATE/DELETE/DDL.
DO $metadata$
DECLARE
  row_data record;
BEGIN
  IF to_regclass('public._prisma_migrations') IS NOT NULL THEN
    FOR row_data IN EXECUTE $query$
      SELECT migration_name,
             checksum,
             started_at,
             finished_at,
             rolled_back_at,
             applied_steps_count
      FROM public._prisma_migrations
      ORDER BY started_at, migration_name
    $query$
    LOOP
      RAISE NOTICE 'PRISMA_MIGRATION_METADATA %', row_to_json(row_data)::text;
    END LOOP;
  ELSE
    RAISE NOTICE 'PRISMA_MIGRATION_METADATA table_absent';
  END IF;
END
$metadata$;
