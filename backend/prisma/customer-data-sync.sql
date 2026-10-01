-- Ride Boss customer-data-sync schema.
-- REVIEW/APPROVAL REQUIRED before applying to production Neon.
-- This file is not executed automatically by Render.

CREATE TABLE IF NOT EXISTS "CustomerDataSync" (
  "userId" TEXT NOT NULL,
  "filterConfig" JSONB,
  "goToGroups" JSONB,
  "noGoGroups" JSONB,
  "sourceDeviceId" TEXT,
  "updatedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "CustomerDataSync_pkey" PRIMARY KEY ("userId"),
  CONSTRAINT "CustomerDataSync_userId_fkey"
    FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE TABLE IF NOT EXISTS "RideHistorySync" (
  "id" TEXT NOT NULL,
  "userId" TEXT NOT NULL,
  "clientRideId" TEXT NOT NULL,
  "platform" TEXT NOT NULL,
  "dateString" TEXT NOT NULL,
  "timeString" TEXT NOT NULL,
  "fare" DOUBLE PRECISION NOT NULL,
  "pickupDistance" DOUBLE PRECISION NOT NULL,
  "pickupArea" TEXT NOT NULL,
  "dropDistance" DOUBLE PRECISION NOT NULL,
  "dropArea" TEXT NOT NULL,
  "decision" TEXT NOT NULL,
  "decisionReason" TEXT NOT NULL,
  "processingTimeMs" INTEGER NOT NULL,
  "occurredAt" TIMESTAMP(3) NOT NULL,
  "screenshotUrl" TEXT,
  "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updatedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "RideHistorySync_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "RideHistorySync_userId_fkey"
    FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "RideHistorySync_userId_clientRideId_key"
  ON "RideHistorySync"("userId", "clientRideId");

CREATE INDEX IF NOT EXISTS "RideHistorySync_userId_occurredAt_idx"
  ON "RideHistorySync"("userId", "occurredAt");
