#!/usr/bin/env bash
set -euo pipefail

: "${DATABASE_URL:?DATABASE_URL is required}"
case "$DATABASE_URL" in
  *localhost:5432/rideboss_migration_rehearsal*) ;;
  *)
    echo "Refusing migration rehearsal: DATABASE_URL is not the dedicated local disposable database." >&2
    exit 2
    ;;
esac

mkdir -p ../validation
BASELINE="20260915000100_baseline_deployed_15ca93d"
BASELINE_SQL="prisma/migrations/${BASELINE}/migration.sql"
FIXTURE_SQL="prisma/rehearsal/legacy-synthetic.sql"

export NODE_ENV=test
export PAYMENT_EXTERNAL_HANDOFF_ENABLED=false
unset CO_ADMIN_EMAIL || true

printf '%s\n' '== Apply repository-derived deployed-schema baseline to empty disposable DB ==' | tee ../validation/migration-rehearsal.txt
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f "$BASELINE_SQL" >> ../validation/migration-rehearsal.txt

printf '%s\n' '== Verify baseline DDL matches repository-derived deployed datamodel ==' | tee -a ../validation/migration-rehearsal.txt
npx prisma migrate diff \
  --from-url "$DATABASE_URL" \
  --to-schema-datamodel prisma/baseline/deployed-15ca93d.schema.prisma \
  --exit-code | tee -a ../validation/migration-rehearsal.txt

printf '%s\n' '== Insert synthetic legacy rows before additive migration ==' | tee -a ../validation/migration-rehearsal.txt
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f "$FIXTURE_SQL" >> ../validation/migration-rehearsal.txt

printf '%s\n' '== Rehearse baseline adoption then migrate deploy ==' | tee -a ../validation/migration-rehearsal.txt
npx prisma migrate resolve --applied "$BASELINE" | tee -a ../validation/migration-rehearsal.txt
npx prisma migrate deploy | tee -a ../validation/migration-rehearsal.txt

printf '%s\n' '== Verify migrated DB matches PR #5 target datamodel ==' | tee -a ../validation/migration-rehearsal.txt
npx prisma migrate diff \
  --from-url "$DATABASE_URL" \
  --to-schema-datamodel prisma/schema.prisma \
  --exit-code | tee -a ../validation/migration-rehearsal.txt

printf '%s\n' '== Verify legacy preservation and additive constraints ==' | tee -a ../validation/migration-rehearsal.txt
npx tsx --test src/tests/payment-migration-rehearsal-db.test.ts \
  | tee ../validation/payment-migration-rehearsal.tap

printf '%s\n' '== Verify synthetic historical identity collision stops backfill with no writes ==' | tee -a ../validation/migration-rehearsal.txt
set +e
npx tsx prisma/backfill-verified-payment-identities.ts > ../validation/backfill-collision.txt 2>&1
collision_status=$?
set -e
if [[ $collision_status -eq 0 ]]; then
  echo "Expected synthetic backfill collision but dry run succeeded." >&2
  cat ../validation/backfill-collision.txt >&2
  exit 1
fi
grep -qi 'collision detected' ../validation/backfill-collision.txt
verified_before=$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "Payment" WHERE "verifiedPaymentIdentity" IS NOT NULL;')
[[ "$verified_before" == "0" ]] || { echo "Collision dry run wrote verified identities unexpectedly." >&2; exit 1; }

printf '%s\n' '== Reconcile only the synthetic fixture and rehearse clean dry run/apply ==' | tee -a ../validation/migration-rehearsal.txt
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -c \
  'UPDATE "Payment" SET "utr" = '\''SYNTH-UNIQUE-REF-002'\'' WHERE "id" = '\''rehearsal-payment-b'\'';' \
  >> ../validation/migration-rehearsal.txt
npx tsx prisma/backfill-verified-payment-identities.ts | tee ../validation/backfill-dry-run.txt
verified_after_dry=$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "Payment" WHERE "verifiedPaymentIdentity" IS NOT NULL;')
[[ "$verified_after_dry" == "0" ]] || { echo "Backfill dry run performed writes." >&2; exit 1; }

memberships_before=$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "Membership";')
grants_before=$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "MembershipGrant";')
npx tsx prisma/backfill-verified-payment-identities.ts --apply | tee ../validation/backfill-apply.txt
verified_after_apply=$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "Payment" WHERE "id" IN ('\''rehearsal-payment-a'\'', '\''rehearsal-payment-b'\'') AND "verifiedPaymentIdentity" IS NOT NULL;')
memberships_after=$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "Membership";')
grants_after=$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "MembershipGrant";')
[[ "$verified_after_apply" == "2" ]] || { echo "Expected two synthetic identities after apply." >&2; exit 1; }
[[ "$memberships_before" == "$memberships_after" ]] || { echo "Membership count changed during backfill." >&2; exit 1; }
[[ "$grants_before" == "$grants_after" ]] || { echo "MembershipGrant count changed during backfill." >&2; exit 1; }

printf '%s\n' '== Rehearse Owner/Admin dry run then synthetic apply ==' | tee -a ../validation/migration-rehearsal.txt
npx tsx prisma/prepare-payment-admin-roles.ts | tee ../validation/owner-provisioning-dry-run.txt
[[ "$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "Admin";')" == "0" ]] || { echo "Owner dry run wrote Admin rows." >&2; exit 1; }
[[ "$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "AdminAuditLog";')" == "0" ]] || { echo "Owner dry run wrote audit rows." >&2; exit 1; }

npx tsx prisma/prepare-payment-admin-roles.ts --apply | tee ../validation/owner-provisioning-synthetic-apply.txt
owner_count=$(psql "$DATABASE_URL" -Atc "SELECT count(*) FROM \"Admin\" WHERE lower(\"email\") = 'khaleelspace@gmail.com' AND \"role\" = 'SUPER_ADMIN';")
[[ "$owner_count" == "1" ]] || { echo "Synthetic owner apply did not create exactly one Owner/Admin authorization." >&2; exit 1; }
kaleem_count=$(psql "$DATABASE_URL" -Atc "SELECT count(*) FROM \"Admin\" WHERE lower(\"email\") = 'webkaleem@gmail.com';")
[[ "$kaleem_count" == "0" ]] || { echo "Cancelled Kaleem Co-Admin was provisioned unexpectedly." >&2; exit 1; }
[[ "$(psql "$DATABASE_URL" -Atc 'SELECT count(*) FROM "AdminAuditLog" WHERE "action" = '\''PAYMENT_ADMIN_ROLE_LINKED'\'';')" == "1" ]] || { echo "Owner/Admin audit count mismatch." >&2; exit 1; }

printf '%s\n' '== Run security, staging isolation, Owner/Admin and payment concurrency suites against migrated schema ==' | tee -a ../validation/migration-rehearsal.txt
npx tsx --test src/tests/payment-verification.test.ts \
  | tee ../validation/payment-security-migrated.tap
npx tsx --test src/tests/payment-staging-safety-db.test.ts \
  | tee ../validation/payment-staging-safety-migrated.tap
npx tsx --test src/tests/payment-admin-provisioning-db.test.ts \
  | tee ../validation/payment-admin-provisioning-migrated.tap
npx tsx --test src/tests/payment-concurrency-db.test.ts \
  | tee ../validation/payment-concurrency-migrated.tap
npx tsx --test src/tests/payment-create-order-idempotency-db.test.ts \
  | tee ../validation/payment-create-idempotency-migrated.tap

printf '%s\n' 'Migration rehearsal completed successfully on disposable PostgreSQL 16.' | tee -a ../validation/migration-rehearsal.txt
