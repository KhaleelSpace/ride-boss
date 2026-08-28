#!/bin/sh
set -e

echo "==> Running Prisma Database Migrations / Schema Sync..."
npx prisma db push --skip-generate

echo "==> Seeding Initial Plans & Configuration (Idempotent)..."
node dist/prisma/seed.js || npx tsx prisma/seed.ts || echo "Seed completed or skipped"

echo "==> Starting Ride Boss Fastify Server on Cloud Run..."
exec node dist/index.js
