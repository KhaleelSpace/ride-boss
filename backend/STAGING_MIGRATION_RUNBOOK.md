# Ride Boss PR #5 — Staging Migration Runbook

This document is **preparation only**. It does not authorize or perform a Neon connection, database mutation, deployment, role change, payment, merge, or production change. Actual staging migration requires a separate explicit user authorization and an authorized operator environment.

## 1. Scope and reviewed inputs

- Repository: `KhaleelSpace/ride-boss`
- Branch: `membership-payment-flow`
- Reviewed migration source checkpoint: `b21e02eaddb929e33d91b555e10ccfbc2605c21d`
- Pull request: PR #5
- Intended database target: Neon PostgreSQL 16 branch `pr5-staging`
- Required database: `rideboss`
- Required schema for application objects: `public`
- Required staging endpoint identifier: `ep-little-butterfly-azhrve4a`
- Forbidden production endpoint identifier: `ep-rapid-surf-azvxfe15`

There is **no fallback migration revision**. The reviewed migration files are pinned by content hash below. A later documentation-only commit may contain this runbook, but migration execution is allowed only when the reviewed checkpoint remains an ancestor of the checkout **and** all pinned files still match their reviewed SHA-256 values.

### Reviewed file hashes

| File | SHA-256 |
| --- | --- |
| `prisma/migrations/20260915000100_baseline_deployed_15ca93d/migration.sql` | `f002bb81750a3788a39c1469e68541c10a007c4e0c9d2a67b0e010fc60e5e9ac` |
| `prisma/migrations/20260915000200_pr5_payment_admin/migration.sql` | `d32af82464aea306ec3e870c02b6f82557f00efc546550d8884b472aca06ea40` |
| `prisma/migrations/migration_lock.toml` | `1db17a8d051aa136110736752c5e1f8b7ed92b6ea8e803112fbbe2497047c210` |
| `prisma/baseline/deployed-15ca93d.schema.prisma` | `6228cbdc7a7975ec62dcc803e8fa81c6c258799d22d6ddcb5311fde25b491137` |
| `prisma/schema.prisma` | `8e0bc883688d572c44e6f70096a748e1720e50d36d043a1480a82d90ebb158fc` |
| `prisma/rehearsal/staging-schema-metadata-readonly.sql` | `a4745a733db31dc89fd72df13e2a5a16e4a80dbb8c8b5472146395944f74f9de` |
| `prisma/backfill-verified-payment-identities.ts` | `2d73e19d6281649019feb52ec2cb9ec66d5eec4102dfe3cd3c7e740dcf212361` |
| `prisma/prepare-payment-admin-roles.ts` | `4daa4c3cd6f79c22413ca3985e0a59056b921747cb85b2e83637d51f4133ffca` |
| `package-lock.json` | `1750726987fe1e63d8453160fd449bbc4f040c511e688118cd12596568ebc0ec` |

The lockfile resolves Prisma CLI `5.22.0`, `@prisma/client` `5.22.0`, and `tsx` `4.23.12`.

## 2. Execution environment required later

Use an authorized Linux or macOS operator shell with:

- a real Git checkout of `KhaleelSpace/ride-boss` on `membership-payment-flow`;
- Git network access to confirm the current remote branch;
- Node.js 20 and npm 10;
- PostgreSQL client utilities, including `psql`;
- permission to read the exact `pr5-staging` Neon connection secret;
- permission to view the exact `pr5-staging` hostname in Neon Console;
- permission, after separate migration authorization, to create a Neon recovery branch from `pr5-staging` before the first database mutation.

Do not guess the Neon hostname. The exact hostname has not been committed to the repository. Obtain it directly from Neon Console for endpoint `ep-little-butterfly-azhrve4a` and pin it in the operator environment as `EXPECTED_STAGING_HOST`. The guard below requires an exact string match and also validates the expected endpoint prefix and `.neon.tech` suffix.

## 3. Repository and toolchain preflight

Run from the repository root. Any failure stops the procedure.

```bash
set -euo pipefail
set +x

MIGRATION_REVIEW_SHA='b21e02eaddb929e33d91b555e10ccfbc2605c21d'
export MIGRATION_REVIEW_SHA

git fetch origin membership-payment-flow
git switch membership-payment-flow
git pull --ff-only origin membership-payment-flow

git merge-base --is-ancestor "$MIGRATION_REVIEW_SHA" HEAD
printf 'Current checkout: %s\n' "$(git rev-parse HEAD)"

git status --short
cd backend

npm ci --include=dev --no-audit --no-fund

test -x ./node_modules/.bin/prisma
test -x ./node_modules/.bin/tsx

PRISMA='./node_modules/.bin/prisma'
TSX='./node_modules/.bin/tsx'
export PRISMA TSX

"$PRISMA" -v
node -e "const p=require('./package-lock.json'); const x=(k)=>p.packages[k]?.version; if(x('node_modules/prisma')!=='5.22.0'||x('node_modules/@prisma/client')!=='5.22.0'||x('node_modules/tsx')!=='4.23.12') process.exit(1); console.log('Locked Prisma/tsx versions verified.');"
```

Do not use `npx`, `npm exec`, or any command that can implicitly download a package during this procedure. All Prisma and TSX commands below use binaries installed by the locked `npm ci --include=dev` step.

## 4. Verify reviewed file hashes before any database access

Run from `backend/`.

```bash
verify_reviewed_files() {
  node --input-type=commonjs <<'NODE'
const crypto = require('crypto');
const fs = require('fs');

const expected = new Map([
  ['prisma/migrations/20260915000100_baseline_deployed_15ca93d/migration.sql', 'f002bb81750a3788a39c1469e68541c10a007c4e0c9d2a67b0e010fc60e5e9ac'],
  ['prisma/migrations/20260915000200_pr5_payment_admin/migration.sql', 'd32af82464aea306ec3e870c02b6f82557f00efc546550d8884b472aca06ea40'],
  ['prisma/migrations/migration_lock.toml', '1db17a8d051aa136110736752c5e1f8b7ed92b6ea8e803112fbbe2497047c210'],
  ['prisma/baseline/deployed-15ca93d.schema.prisma', '6228cbdc7a7975ec62dcc803e8fa81c6c258799d22d6ddcb5311fde25b491137'],
  ['prisma/schema.prisma', '8e0bc883688d572c44e6f70096a748e1720e50d36d043a1480a82d90ebb158fc'],
  ['prisma/rehearsal/staging-schema-metadata-readonly.sql', 'a4745a733db31dc89fd72df13e2a5a16e4a80dbb8c8b5472146395944f74f9de'],
  ['prisma/backfill-verified-payment-identities.ts', '2d73e19d6281649019feb52ec2cb9ec66d5eec4102dfe3cd3c7e740dcf212361'],
  ['prisma/prepare-payment-admin-roles.ts', '4daa4c3cd6f79c22413ca3985e0a59056b921747cb85b2e83637d51f4133ffca'],
  ['package-lock.json', '1750726987fe1e63d8453160fd449bbc4f040c511e688118cd12596568ebc0ec'],
]);

for (const [path, wanted] of expected) {
  const actual = crypto.createHash('sha256').update(fs.readFileSync(path)).digest('hex');
  if (actual !== wanted) {
    console.error(`ERROR: reviewed file hash mismatch: ${path}`);
    process.exit(1);
  }
}
console.log('Reviewed migration/tool files match pinned SHA-256 values.');
NODE
}

verify_reviewed_files
```

A hash mismatch is a hard stop. Do not substitute an older revision or continue with a changed migration file.

## 5. Secret-safe staging connection setup

Never put a password or full database URI directly in a shell command, shell history entry, chat, committed file, or CI log. Keep shell tracing disabled.

Preferred options are:

1. load `DATABASE_URL` from an approved secret store into the process environment without echoing it; or
2. use hidden interactive input in an authorized operator shell.

Hidden interactive input example:

```bash
set +x

read -r -p 'Exact Neon pr5-staging hostname from Console: ' EXPECTED_STAGING_HOST
read -r -s -p 'Neon pr5-staging DATABASE_URL (hidden): ' DATABASE_URL
printf '\n'

export EXPECTED_STAGING_HOST DATABASE_URL
export STAGING_DATABASE_ENDPOINT_ID='ep-little-butterfly-azhrve4a'
export NODE_ENV='production'
export STAGING_MODE='true'
export PAYMENT_MODE='UPI_MANUAL'
export PAYMENT_EXTERNAL_HANDOFF_ENABLED='false'

# Do not run `set -x` anywhere in this procedure.
```

For the later staging backend deployment, preserve the repository-required isolation configuration from `backend/.env.staging.example`:

- `NODE_ENV=production`
- `STAGING_MODE=true`
- `STAGING_DATABASE_ENDPOINT_ID=ep-little-butterfly-azhrve4a`
- `PAYMENT_MODE=UPI_MANUAL`
- `PAYMENT_EXTERNAL_HANDOFF_ENABLED=false`
- staging-only JWT/session secrets from the service secret store
- genuine Google OAuth values for the staging registration
- no `CO_ADMIN_EMAIL`

The Android staging build must later receive the real staging API endpoint through `RIDE_BOSS_STAGING_API_BASE_URL`. It must be an exact HTTPS base URL ending in `/api/v1/`. Until a real staging backend exists, the repository uses a non-routable `.invalid` placeholder; that placeholder build is not a usable staging device APK.

## 6. Non-network URL guard

Define this guard before any database command. It validates the URL locally and never prints credentials.

```bash
verify_staging_url() {
  node --input-type=commonjs <<'NODE'
const raw = process.env.DATABASE_URL || '';
const expectedHost = (process.env.EXPECTED_STAGING_HOST || '').trim().toLowerCase();
const endpointId = process.env.STAGING_DATABASE_ENDPOINT_ID || '';

function fail(message) {
  console.error(`ERROR: ${message}`);
  process.exit(1);
}

if (!raw) fail('DATABASE_URL is missing.');
if (endpointId !== 'ep-little-butterfly-azhrve4a') fail('Unexpected staging endpoint identifier.');
if (!expectedHost) fail('EXPECTED_STAGING_HOST is missing.');

const escapedEndpoint = endpointId.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const hostnamePattern = new RegExp(`^${escapedEndpoint}(?:-pooler)?\\.[a-z0-9.-]+\\.neon\\.tech$`);
if (!hostnamePattern.test(expectedHost)) fail('EXPECTED_STAGING_HOST is not a trusted Neon hostname for the reviewed staging endpoint.');
if (expectedHost.includes('ep-rapid-surf-azvxfe15')) fail('Production endpoint is forbidden.');

let parsed;
try {
  parsed = new URL(raw);
} catch {
  fail('DATABASE_URL is not a valid URL.');
}

if (parsed.protocol !== 'postgresql:') fail('DATABASE_URL must use the postgresql:// scheme.');
if (parsed.hostname.toLowerCase() !== expectedHost) fail('DATABASE_URL hostname does not exactly match EXPECTED_STAGING_HOST.');
if (parsed.hostname.includes('ep-rapid-surf-azvxfe15')) fail('DATABASE_URL targets the forbidden production endpoint.');
if (!parsed.username || !parsed.password) fail('DATABASE_URL must contain database credentials.');

let databaseName;
try {
  databaseName = decodeURIComponent(parsed.pathname.replace(/^\//, ''));
} catch {
  fail('DATABASE_URL database path is malformed.');
}
if (databaseName !== 'rideboss') fail('DATABASE_URL must target database rideboss.');

const sslmode = parsed.searchParams.get('sslmode');
if (sslmode !== 'require' && sslmode !== 'verify-full') fail('TLS is required: sslmode must be require or verify-full.');

const schema = parsed.searchParams.get('schema');
if (schema !== null && schema !== 'public') fail('If schema is specified, it must be public.');

const channelBinding = parsed.searchParams.get('channel_binding');
if (channelBinding !== null && channelBinding !== 'require') fail('If channel_binding is specified, it must be require.');

const pgbouncer = parsed.searchParams.get('pgbouncer');
if (pgbouncer !== null && pgbouncer !== 'true') fail('If pgbouncer is specified, it must be true.');

for (const forbidden of ['options', 'search_path', 'dbname', 'host', 'ssl']) {
  if (parsed.searchParams.has(forbidden)) fail(`Connection override ${forbidden} is not permitted in this runbook.`);
}

console.log('Staging URL guard passed for the exact trusted hostname; secret not displayed.');
NODE
}

verify_staging_url
```

This guard is intentionally stricter than the backend's endpoint-substring startup check. It requires the exact operator-pinned hostname, database `rideboss`, TLS, and safe schema/connection overrides.

## 7. Read-only connected target verification

Only after separate authorization to connect to Neon, use this read-only check before every database-changing phase.

```bash
verify_connected_staging_target() {
  verify_reviewed_files
  verify_staging_url

  local identity
  identity="$(PGAPPNAME='rideboss-pr5-staging-migration' \
    psql "$DATABASE_URL" --no-psqlrc -X -v ON_ERROR_STOP=1 -Atqc \
      "SELECT current_database() || '|' || current_schema() || '|' || current_setting('server_version_num');")"

  case "$identity" in
    rideboss\|public\|16*) ;;
    *)
      printf 'ERROR: connected target identity check failed.\n' >&2
      return 1
      ;;
  esac

  printf 'Connected target verified: database=rideboss schema=public PostgreSQL=16.x\n'
}
```

Do not print `DATABASE_URL`. Do not use `psql` flags that echo the connection string.

## 8. Read-only schema comparison before baseline adoption

Before any mutation, capture schema-only evidence and require an exact baseline comparison.

```bash
CHECKPOINT_DIR="../validation/staging-migration-$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$CHECKPOINT_DIR"
chmod 700 "$CHECKPOINT_DIR"

verify_connected_staging_target

psql "$DATABASE_URL" --no-psqlrc -X -v ON_ERROR_STOP=1 \
  -f prisma/rehearsal/staging-schema-metadata-readonly.sql \
  > "$CHECKPOINT_DIR/schema-metadata-readonly.txt"

"$PRISMA" migrate diff \
  --from-url "$DATABASE_URL" \
  --to-schema-datamodel prisma/baseline/deployed-15ca93d.schema.prisma \
  --exit-code \
  > "$CHECKPOINT_DIR/baseline-diff.txt"
```

The baseline comparison must exit successfully with no schema difference. A mismatch is a hard stop. Do not use `prisma db push`, do not modify the baseline to fit the database, and do not mark the baseline applied until the mismatch is independently reviewed.

## 9. Concrete recovery checkpoint before the first mutation

After the read-only comparison passes, but **before** `migrate resolve`, create a recovery checkpoint in Neon Console as a separate authorized operator action:

1. Create a new Neon branch directly from the current `pr5-staging` branch point.
2. Use a name such as `pr5-staging-pre-pr5-migration-YYYYMMDD-HHMM`.
3. Record the recovery branch ID, parent branch ID, creation timestamp, and source branch point in the operator change record.
4. Do not point application services or this migration shell at the recovery branch.
5. Confirm the recovery branch exists before continuing.

Do not create this checkpoint during preparation. Do not automatically restore from it. If any later phase fails, preserve both the failed staging target and the recovery checkpoint for review; restoration is a separate explicitly authorized decision.

## 10. Phase A — adopt the reviewed baseline

This is the first database-changing operation. Re-run all guards immediately before it.

```bash
verify_connected_staging_target

BASELINE_MIGRATION='20260915000100_baseline_deployed_15ca93d'
"$PRISMA" migrate resolve --applied "$BASELINE_MIGRATION"
```

Immediately verify the migration ledger checksum against the actual reviewed file hash:

```sql
SELECT
  migration_name,
  checksum,
  checksum = 'f002bb81750a3788a39c1469e68541c10a007c4e0c9d2a67b0e010fc60e5e9ac' AS checksum_matches,
  finished_at IS NOT NULL AS finished,
  rolled_back_at IS NULL AS not_rolled_back
FROM public._prisma_migrations
WHERE migration_name = '20260915000100_baseline_deployed_15ca93d';
```

Required result: exactly one row, `checksum_matches = true`, `finished = true`, and `not_rolled_back = true`.

If this command or verification fails, stop. Do not automatically run `migrate resolve --rolled-back`, delete ledger rows, reset the database, drop objects, or alter data.

## 11. Phase B — apply the PR #5 additive migration

Re-run all target and file guards again immediately before `migrate deploy`.

```bash
verify_connected_staging_target
"$PRISMA" migrate deploy
```

### 11.1 Ledger checksum verification

```sql
WITH expected(migration_name, expected_checksum) AS (
  VALUES
    ('20260915000100_baseline_deployed_15ca93d', 'f002bb81750a3788a39c1469e68541c10a007c4e0c9d2a67b0e010fc60e5e9ac'),
    ('20260915000200_pr5_payment_admin', 'd32af82464aea306ec3e870c02b6f82557f00efc546550d8884b472aca06ea40')
)
SELECT
  e.migration_name,
  m.checksum,
  e.expected_checksum,
  m.checksum = e.expected_checksum AS checksum_matches,
  m.finished_at IS NOT NULL AS finished,
  m.rolled_back_at IS NULL AS not_rolled_back
FROM expected e
LEFT JOIN public._prisma_migrations m USING (migration_name)
ORDER BY e.migration_name;
```

Both rows must exist and report `checksum_matches = true`, `finished = true`, and `not_rolled_back = true`.

### 11.2 Exact public-schema column verification

```sql
SELECT
  table_schema,
  table_name,
  column_name,
  data_type,
  udt_name,
  is_nullable
FROM information_schema.columns
WHERE table_schema = 'public'
  AND (
    (table_name = 'Admin' AND column_name = 'linkedUserId')
    OR
    (table_name = 'Payment' AND column_name IN (
      'verifiedPaymentIdentity',
      'createIdempotencyKey',
      'createIntentFingerprint',
      'createResponseJson'
    ))
  )
ORDER BY table_name, column_name;
```

Required result: exactly five rows. Each must have `data_type = 'text'`, `udt_name = 'text'`, and `is_nullable = 'YES'`.

### 11.3 Exact public-schema unique-index verification

```sql
SELECT
  idx.relname AS index_name,
  ix.indisunique,
  array_agg(att.attname ORDER BY ord.ordinality) AS indexed_columns
FROM pg_index ix
JOIN pg_class tbl ON tbl.oid = ix.indrelid
JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
JOIN pg_class idx ON idx.oid = ix.indexrelid
JOIN LATERAL unnest(ix.indkey) WITH ORDINALITY AS ord(attnum, ordinality) ON true
JOIN pg_attribute att ON att.attrelid = tbl.oid AND att.attnum = ord.attnum
WHERE ns.nspname = 'public'
  AND idx.relname IN (
    'Admin_linkedUserId_key',
    'Payment_verifiedPaymentIdentity_key',
    'Payment_userId_createIdempotencyKey_key'
  )
GROUP BY idx.relname, ix.indisunique
ORDER BY idx.relname;
```

Required result:

- `Admin_linkedUserId_key`: unique, columns `{linkedUserId}`
- `Payment_verifiedPaymentIdentity_key`: unique, columns `{verifiedPaymentIdentity}`
- `Payment_userId_createIdempotencyKey_key`: unique, columns `{userId,createIdempotencyKey}` in that order

### 11.4 Exact Admin-to-User foreign-key verification

```sql
SELECT
  con.conname AS constraint_name,
  src_ns.nspname AS source_schema,
  src.relname AS source_table,
  src_att.attname AS source_column,
  ref_ns.nspname AS referenced_schema,
  ref.relname AS referenced_table,
  ref_att.attname AS referenced_column,
  con.confdeltype,
  con.confupdtype,
  pg_get_constraintdef(con.oid, true) AS definition
FROM pg_constraint con
JOIN pg_class src ON src.oid = con.conrelid
JOIN pg_namespace src_ns ON src_ns.oid = src.relnamespace
JOIN pg_class ref ON ref.oid = con.confrelid
JOIN pg_namespace ref_ns ON ref_ns.oid = ref.relnamespace
JOIN LATERAL unnest(con.conkey) WITH ORDINALITY AS src_key(attnum, ordinality) ON true
JOIN LATERAL unnest(con.confkey) WITH ORDINALITY AS ref_key(attnum, ordinality)
  ON ref_key.ordinality = src_key.ordinality
JOIN pg_attribute src_att ON src_att.attrelid = src.oid AND src_att.attnum = src_key.attnum
JOIN pg_attribute ref_att ON ref_att.attrelid = ref.oid AND ref_att.attnum = ref_key.attnum
WHERE con.contype = 'f'
  AND src_ns.nspname = 'public'
  AND ref_ns.nspname = 'public'
  AND src.relname = 'Admin'
  AND con.conname = 'Admin_linkedUserId_fkey';
```

Required result: one row linking `public."Admin"."linkedUserId"` to `public."User"."id"`, with `confdeltype = 'n'` (`ON DELETE SET NULL`) and `confupdtype = 'c'` (`ON UPDATE CASCADE`).

### 11.5 Datamodel convergence check

```bash
verify_connected_staging_target
"$PRISMA" migrate diff \
  --from-url "$DATABASE_URL" \
  --to-schema-datamodel prisma/schema.prisma \
  --exit-code
```

A non-empty schema difference is a hard stop.

## 12. Phase C — backfill dry-run only

Backfill application is **not** part of this migration runbook. Keep the dry-run separate and do not append `--apply`.

```bash
verify_connected_staging_target
"$TSX" prisma/backfill-verified-payment-identities.ts
```

Required behavior:

- no database writes;
- candidate count is reported;
- collisions cause a non-zero exit;
- any collision stops the procedure for manual review.

Do not submit synthetic payment references, invent manual payment details, or run the backfill with `--apply` under this runbook.

## 13. Owner/Admin provisioning is deferred

Do **not** run `prepare-payment-admin-roles.ts` during schema migration setup, even in dry-run mode, unless genuine staging Google authentication already exists and has created/resolved the intended verified staging user.

After a real staging backend is deployed, the staging Android/web OAuth registration is working, and a genuine verified staging Google sign-in exists, a separate authorized role-preparation step may run:

```bash
verify_connected_staging_target
"$TSX" prisma/prepare-payment-admin-roles.ts
```

That future step remains dry-run first. `--apply` is a separate explicit authorization and is not covered by this document.

## 14. Stop-on-failure procedure

The operator shell must keep `set -euo pipefail` enabled and `set +x` in effect. Any guard, Prisma, `psql`, checksum, schema comparison, or verification failure means **stop immediately**.

On failure:

1. do not run the next phase;
2. do not automatically reset or drop the database;
3. do not run `prisma migrate reset`;
4. do not automatically run `prisma migrate resolve --rolled-back` or mark a failed migration applied;
5. do not delete or edit rows in `public._prisma_migrations`;
6. do not apply manual DDL or data fixes;
7. do not run the payment backfill with `--apply`;
8. do not provision or alter Admin/Owner roles;
9. preserve the failed `pr5-staging` target and the pre-mutation recovery branch;
10. capture read-only diagnostics and request a new explicit remediation decision.

Safe read-only failure diagnostics:

```sql
SELECT
  migration_name,
  checksum,
  started_at,
  finished_at,
  rolled_back_at,
  applied_steps_count,
  logs
FROM public._prisma_migrations
WHERE finished_at IS NULL OR rolled_back_at IS NOT NULL
ORDER BY started_at;
```

Do not treat the recovery checkpoint as permission to restore automatically. Restoration, migration-ledger remediation, or any data repair is a separate reviewed action.

## 15. Evidence already available and not required to be rerun for this documentation change

The existing PR #5 validation evidence at source checkpoint `b21e02eaddb929e33d91b555e10ccfbc2605c21d` already rehearsed these migration mechanics on disposable PostgreSQL 16:

- baseline DDL matched the repository-derived baseline datamodel;
- baseline adoption plus `migrate deploy` applied the additive migration successfully;
- migrated schema matched `prisma/schema.prisma` with no difference;
- migration rehearsal tests: 4 passed;
- migrated payment-security tests: 11 passed;
- staging-isolation database test: 1 passed;
- Owner/Admin provisioning database tests: 6 passed on synthetic disposable data;
- payment concurrency tests: 7 passed;
- create-order idempotency tests: 6 passed.

That evidence validates disposable rehearsal mechanics only. It does **not** authorize a Neon connection, prove the current Neon schema matches the baseline, prove a real staging hostname, provision a real Owner/Admin, validate genuine Google staging authentication, or authorize any database mutation.

## 16. Separate authorization boundary

Before any actual `pr5-staging` connection or mutation, the operator must have all of the following:

- explicit user authorization for the staging migration session;
- exact `pr5-staging` hostname copied from Neon Console;
- the staging `DATABASE_URL` supplied through a secret-safe mechanism;
- the current branch checked out and pinned file hashes verified;
- the read-only baseline comparison passed;
- the Neon recovery branch created and recorded;
- confirmation that the target remains endpoint `ep-little-butterfly-azhrve4a`, database `rideboss`, schema `public`, PostgreSQL 16;
- confirmation that production endpoint `ep-rapid-surf-azvxfe15` is not involved.

This runbook must never be interpreted as standing authorization to connect to or mutate Neon.
