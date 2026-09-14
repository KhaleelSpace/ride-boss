# Payment / Admin Schema Deployment Plan

This document is a deployment-readiness plan only. It does not authorize or perform a production migration, role assignment, payment, or backfill.

## Current repository deployment architecture

The backend uses PostgreSQL through Prisma. The repository currently has **no committed `backend/prisma/migrations/` history**. Existing deployment entry points still synchronize schema with `prisma db push`:

- `backend/render.yaml` uses `npx prisma db push --skip-generate && npm start`.
- `backend/docker-entrypoint.sh` runs `npx prisma db push --skip-generate` before starting Fastify.
- `backend/cloudbuild.yaml` builds/deploys the Docker image to Cloud Run, so that container entry point also matters for Cloud Run deployments.
- CI uses `prisma db push` only against its disposable PostgreSQL service to create the isolated test schema.

`prisma db push` and `prisma migrate deploy` are not interchangeable. Production must not be switched to `migrate deploy` until migration history has been established and reviewed against the real deployed schema.

## Additive schema required by PR #5

Relative to `main`, the payment/admin work requires these persistent database changes:

1. `Admin.linkedUserId` plus the one-to-one link to `User` and its unique constraint. This powers the same server-side admin authorization for the linked verified Google identity on Android while preserving the Admin record used by the website.
2. `Payment.verifiedPaymentIdentity` with a unique constraint for canonical independently verified payment identity.
3. Create-order idempotency fields on `Payment`:
   - `createIdempotencyKey` (nullable for historical rows),
   - `createIntentFingerprint` (nullable for historical rows),
   - `createResponseJson` (nullable for historical rows),
   - a database unique constraint on `(userId, createIdempotencyKey)`.

Historical payment rows need no create-order-idempotency backfill because the new fields are nullable. New create-order requests populate them atomically.

## Required migration-history transition before production

Perform these steps on a production-like database copy first, not on production:

1. Capture a database backup and record the exact deployed PostgreSQL schema.
2. Compare the live schema to the Prisma schema that is actually deployed today. Do not assume `main` exactly equals production merely because it is the default branch.
3. Establish a Prisma migration baseline for the already-deployed schema. The baseline SQL must represent the schema that already exists, and it must be reviewed before using `prisma migrate resolve --applied <baseline>` on any live database.
4. Create a separate additive migration from that baseline to the PR #5 target schema. Review the generated SQL for the three groups above, especially unique constraints and foreign keys.
5. Apply the migration to a restored/staging copy with `npx prisma migrate deploy` and run the full backend security plus real-PostgreSQL concurrency suites against that migrated copy.
6. Only after the migration history and staging result are accepted should deployment commands be changed from runtime `db push` to controlled `prisma migrate deploy`. Do not leave production startup performing both mechanisms.

The current PR validation workflow intentionally keeps `db push` limited to a fresh disposable CI database. That validates the target schema but is not the production migration procedure.

## Historical verified-payment identity backfill

After the nullable `verifiedPaymentIdentity` column exists, but before relying on new manual approvals in production:

1. Run `tsx prisma/backfill-verified-payment-identities.ts` **without** `--apply` against the intended database. This is the required dry run and performs no writes.
2. The dry run derives canonical identities only for historical payments where `isMembershipApplied = true` and no canonical identity is stored. It now checks both candidate rows and already-populated identities, so partial previous runs cannot hide a collision.
3. If any canonical identity collision is reported, stop. Reconcile the underlying historical records manually from authoritative receiving-side evidence. Do not fabricate or edit a UTR merely to satisfy the constraint.
4. After a clean dry run and reviewed count, run the same script with `--apply` in the controlled maintenance window. Its updates are executed transactionally.
5. Verify that every historical applied payment with usable authoritative reference data has the expected canonical identity and that no membership/grant counts changed as a side effect.

## Owner/Admin provisioning order

Role provisioning is separate from schema migration and payment backfill. The current rollout target is only `khaleelspace@gmail.com` as `SUPER_ADMIN` / Owner/Admin. `CO_ADMIN_EMAIL` is ignored; `webkaleem@gmail.com` is not automatically provisioned. The provisioning script must be dry-run first. If it reports an existing Kaleem Admin record, treat that as a separate setup-verification issue and do not change it as part of this rollout.

No production role provisioning is performed by CI or by this plan.

## Production go/no-go checks before any future deployment

Before a production change is authorized, confirm all of the following on the final commit: migration SQL reviewed on a production-like copy; verified-payment backfill dry run clean; owner provisioning dry run resolves exactly one verified Khaleel user with no link conflict; security tests pass; existing payment approval concurrency tests pass; create-order idempotency tests pass; Android unit/build validation passes; browser Owner/Admin review flow is exercised against staging; and the Samsung checkout verifies retry/new-QR behavior against staging.

## PR #5 staging-preparation migration candidates

The branch now carries **review candidates**, not a production-approved migration history:

- `prisma/baseline/deployed-15ca93d.schema.prisma` — repository-derived snapshot of the Prisma schema at deployed source revision `15ca93d75d1951d4b0ca2197bd78e3782666d092`.
- `prisma/migrations/20260915000100_baseline_deployed_15ca93d/migration.sql` — baseline DDL candidate for disposable rehearsal and eventual `migrate resolve --applied` only after complete schema-only comparison.
- `prisma/migrations/20260915000200_pr5_payment_admin/migration.sql` — additive PR #5 columns, unique indexes and Owner/Admin user foreign key.
- `prisma/rehearsal/legacy-synthetic.sql` — synthetic legacy fixture for the disposable PostgreSQL 16 rehearsal.
- `prisma/rehearsal/staging-schema-metadata-readonly.sql` — consolidated read-only metadata export request for Neon `pr5-staging`.

CI rehearses the baseline and additive migration with the lockfile-resolved Prisma 5.22.0 on disposable PostgreSQL 16 and verifies the resulting schema against the Prisma datamodel. This demonstrates migration mechanics and constraints for synthetic legacy data. It does **not** prove that historical production payment references are collision-free and it does not establish that the Neon staging-copy schema exactly matches the repository-derived baseline.

Before any Neon staging migration, the complete read-only `pr5-staging` schema metadata must be compared with the baseline candidate. A partial list of known columns/indexes is not enough to mark a baseline as applied.
