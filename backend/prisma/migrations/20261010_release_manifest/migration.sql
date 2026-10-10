-- Stage B PREPARED migration, DO NOT apply to production without explicit approval.
ALTER TABLE "AppVersion"
  ADD COLUMN "artifactUrl" TEXT,
  ADD COLUMN "apkSha256" TEXT,
  ADD COLUMN "signingSha256" TEXT,
  ADD COLUMN "apkBytes" INTEGER,
  ADD COLUMN "verifiedAt" TIMESTAMP(3),
  ADD COLUMN "publishedAt" TIMESTAMP(3);
