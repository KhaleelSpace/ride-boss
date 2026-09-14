-- PR #5 additive payment/admin schema changes.
-- All columns are nullable for historical-row compatibility. Uniqueness is
-- database-enforced for linked admin identities, canonical verified payments,
-- and user-scoped checkout idempotency keys.

ALTER TABLE "Admin"
ADD COLUMN "linkedUserId" TEXT;

ALTER TABLE "Payment"
ADD COLUMN "verifiedPaymentIdentity" TEXT,
ADD COLUMN "createIdempotencyKey" TEXT,
ADD COLUMN "createIntentFingerprint" TEXT,
ADD COLUMN "createResponseJson" TEXT;

CREATE UNIQUE INDEX "Admin_linkedUserId_key" ON "Admin"("linkedUserId");
CREATE UNIQUE INDEX "Payment_verifiedPaymentIdentity_key" ON "Payment"("verifiedPaymentIdentity");
CREATE UNIQUE INDEX "Payment_userId_createIdempotencyKey_key" ON "Payment"("userId", "createIdempotencyKey");

ALTER TABLE "Admin"
ADD CONSTRAINT "Admin_linkedUserId_fkey"
FOREIGN KEY ("linkedUserId") REFERENCES "User"("id")
ON DELETE SET NULL ON UPDATE CASCADE;
