-- Stage A only: nullable version telemetry on the authorized Device record.
-- Prepared for review. DO NOT apply to production Neon without separate approval.
ALTER TABLE "Device"
  ADD COLUMN "lastSeenVersionCode" INTEGER,
  ADD COLUMN "lastSeenVersionName" TEXT,
  ADD COLUMN "versionReportedAt" TIMESTAMP(3);
