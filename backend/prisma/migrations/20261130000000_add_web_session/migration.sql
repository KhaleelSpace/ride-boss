CREATE TABLE "WebSession" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "tokenHash" TEXT NOT NULL,
    "expiresAt" TIMESTAMP(3) NOT NULL,
    "revokedAt" TIMESTAMP(3),
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "lastUsedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "userAgent" TEXT,
    "ipHash" TEXT NOT NULL,

    CONSTRAINT "WebSession_pkey" PRIMARY KEY ("id")
);

CREATE UNIQUE INDEX "WebSession_tokenHash_key" ON "WebSession"("tokenHash");

CREATE INDEX "WebSession_userId_idx" ON "WebSession"("userId");

CREATE INDEX "WebSession_expiresAt_idx" ON "WebSession"("expiresAt");

ALTER TABLE "WebSession"
ADD CONSTRAINT "WebSession_userId_fkey"
FOREIGN KEY ("userId") REFERENCES "User"("id")
ON DELETE CASCADE ON UPDATE CASCADE;
