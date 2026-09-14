# PR #5 staging preparation

This document prepares an isolated staging deployment. It does **not** authorize or perform a production deployment, Neon migration, role assignment, payment, or merge.

## Review boundary

- `8ad6ad8c4d6b4d534763a5b415fe8045edcd6e28` is the previously reviewed payment/admin implementation snapshot with successful CI.
- The staging/migration preparation added after `8ad6ad8...` is newer implementation and requires its own review. It must not be described as part of the earlier reviewed snapshot merely because the underlying payment implementation was already reviewed.
- Final staging-validation artifacts must identify their exact newer HEAD SHA and comparison merge-base.

## Verified environment boundary

- Production source/deployed revision supplied for this review: `15ca93d75d1951d4b0ca2197bd78e3782666d092` on `main`.
- Production Render service name: `ride-boss-backend`.
- Production database endpoint identifier: `ep-rapid-surf-azvxfe15` — **forbidden for staging**.
- Neon staging branch: `pr5-staging` already exists and is verified as PostgreSQL 16, database `rideboss`, schema `public`; it is being used as a schema-only staging branch for this preparation.
- Staging database endpoint identifier: `ep-little-butterfly-azhrve4a`.
- The supplied staging branch expires September 22, 2026 at 1:31 AM IST.
- Staging `Admin` is verified at zero rows. Do not infer or claim other application-table row counts without separate evidence.
- No staging backend URL exists yet, so no installable staging APK should be distributed yet.

The repository-derived baseline snapshot is `prisma/baseline/deployed-15ca93d.schema.prisma`. It represents the Prisma schema committed at the deployed source revision. It is **not** proof that the live/staging-copy database is byte-for-byte identical. Before touching the Neon staging branch, compare its complete schema-only metadata against this baseline.

## Staging backend source and commands

Deploy only an exact reviewed PR #5 commit SHA. Do not deploy a moving branch without recording its SHA.

- Root directory: `backend`
- Runtime: Node 20 (matches `backend/Dockerfile` and CI)
- Prisma version used by `npm ci`: lockfile-resolved Prisma CLI and `@prisma/client` **5.22.0** (`package.json` declares `^5.19.1`)
- Build command: `npm ci && npx prisma generate && npm run build`
- Normal staging start command *after baseline adoption is reviewed and completed*: `npx prisma migrate deploy && npm start`
- Health check: `/api/v1/health`

Do not use `prisma db push` on the staging branch during the migration rehearsal. The PR #5 staging-validation workflow exercises database suites on the schema produced by baseline adoption plus `prisma migrate deploy`; it must not reset that rehearsal database with `db push` before those suites.

### First-time staging database adoption

Only after the read-only schema export matches the baseline candidate:

1. Record the exact reviewed source SHA and schema export.
2. Mark the baseline migration as already applied on `pr5-staging` with `prisma migrate resolve --applied 20260915000100_baseline_deployed_15ca93d`.
3. Run `prisma migrate deploy` to apply `20260915000200_pr5_payment_admin`.
4. Run the verified-payment identity backfill in dry-run mode only; resolve any collision before `--apply`.
5. Run Owner/Admin provisioning in dry-run mode only. A real staging Owner/Admin apply is a separate authorized step and requires the genuine registered Google-backed Khaleel user to exist first.

This first-time procedure is intentionally separate from the service start command so a baseline is never silently invented at boot.

## Required staging environment variables

Use `backend/.env.staging.example` as names-only documentation; put real secret values in the staging service secret store.

Required isolation controls:

- `NODE_ENV=production` — disables the backend development-token fallback for ordinary staging sign-in.
- `STAGING_MODE=true`
- `STAGING_DATABASE_ENDPOINT_ID=ep-little-butterfly-azhrve4a`
- `DATABASE_URL` — secret for the Neon **pr5-staging** branch only.
- `PAYMENT_EXTERNAL_HANDOFF_ENABLED=false`
- `PAYMENT_MODE=UPI_MANUAL`
- staging-only `JWT_ACCESS_SECRET`, `JWT_REFRESH_SECRET`, `ADMIN_SESSION_SECRET`
- do not configure password-admin bootstrap variables for staging; `STAGING_MODE=true` skips startup password-admin sync
- `GOOGLE_WEB_CLIENT_ID` for the accepted web audience
- `GOOGLE_ANDROID_CLIENT_ID` including/representing the Android OAuth registration for package `com.aistudio.rideboss.rkpvw.staging` and its staging/debug signing certificate
- `OWNER_ADMIN_EMAIL=khaleelspace@gmail.com`
- do **not** set `CO_ADMIN_EMAIL`

Startup staging safety checks reject a database URL that does not contain the configured staging endpoint identifier and reject external payment handoff. The normal password-admin startup sync is skipped in staging. Production defaults are unchanged when `STAGING_MODE=false`.

## Payment isolation

The copied legacy schema contains a production merchant default. A staging service must therefore not rely on a made-up replacement address being non-payable.

With `PAYMENT_EXTERNAL_HANDOFF_ENABLED=false`, create-order still exercises server-authoritative plan/order/idempotency behavior but:

- PhonePe initiation is disabled.
- `Payment.upiIdUsed` is explicitly written as `NULL` for new staging orders.
- no `upi://pay` URI/QR payload is returned.
- the response advertises `STAGING_PAYMENT_DISABLED` rather than a merchant destination.

Synthetic manual-reference/admin tests are allowed only against the isolated staging/disposable database. They do not prove a real incoming payment. Genuine UPI-app handoff/return testing is **not executable in this design** and remains pending until a separately reviewed isolated PSP sandbox/test merchant is configured.

## Staging Android variant

The `staging` build type is designed to install beside production:

- application id: `com.aistudio.rideboss.rkpvw.staging`
- launcher label: `Ride Boss Staging`
- version suffix: `-staging`
- backend URL comes only from `RIDE_BOSS_STAGING_API_BASE_URL`
- the production Render backend host is rejected at runtime for the staging variant
- if no staging backend URL is provided, a non-routable `.invalid` sentinel is compiled instead of falling back to production

Once a real staging backend exists, build with its exact HTTPS API base URL, including `/api/v1/`. Do not distribute the placeholder-target build as a staging test APK.

Because the staging application id differs from production, Google OAuth must have an Android client registered for that package plus the certificate used to sign the staging APK. A synthetic fixture with `emailVerified=true` is not a substitute for this sign-in test.

## Owner/Admin staging validation

Khaleel-only provisioning remains the rollout policy. `webkaleem@gmail.com` must never be newly provisioned by this rollout.

After a genuine Khaleel Google sign-in against staging creates/resolves the staging user:

1. Run the owner provisioning CLI without `--apply`; require exactly one verified Khaleel user and no link conflict.
2. Separately inspect whether any Kaleem Admin authorization already exists. Cancelled provisioning is not proof of revocation.
3. Only in an explicitly authorized staging setup step, apply Owner/Admin and verify one audit record.
4. Android: Khaleel must receive `Owner/Admin` payment access; Kaleem must receive 403/no Payment Review access.
5. Website: Khaleel Google admin login/payment review must succeed; Kaleem must receive 403.

## Consolidated read-only schema evidence still required

Before applying any migration to Neon `pr5-staging`, run `prisma/rehearsal/staging-schema-metadata-readonly.sql` in the Neon SQL editor for that branch and export its result sets. If `_prisma_migrations` exists, additionally export only its migration metadata (`migration_name`, `checksum`, `started_at`, `finished_at`, `rolled_back_at`, `applied_steps_count`).

Do not export customer rows, payment/UTR values, tokens, credentials, connection strings, or a production database dump.
