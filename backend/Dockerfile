# Ride Boss Backend - Production Containerfile for Google Cloud Run

FROM node:20-alpine AS builder

WORKDIR /app

# Install build dependencies and OpenSSL for Prisma
RUN apk add --no-cache openssl libc6-compat

COPY package*.json ./
COPY tsconfig.json ./
COPY prisma ./prisma/

RUN npm ci

# Generate Prisma Client for PostgreSQL
RUN npx prisma generate

COPY src ./src/
COPY public ./public/

# Compile TypeScript to dist/
RUN npm run build

# --- Production Stage ---
FROM node:20-alpine AS runner

WORKDIR /app

RUN apk add --no-cache openssl libc6-compat dumb-init

ENV NODE_ENV=production
ENV HOST=0.0.0.0
# Cloud Run automatically passes PORT env var (usually 8080)
ENV PORT=8080

COPY package*.json ./
COPY tsconfig.json ./

# Install production dependencies only
RUN npm ci --only=production

COPY prisma ./prisma/
# Generate Prisma Client in production environment
RUN npx prisma generate

# Copy compiled JavaScript and static assets from builder
COPY --from=builder /app/dist ./dist
COPY --from=builder /app/public ./public

# Ensure entrypoint script is executable
COPY docker-entrypoint.sh ./
RUN chmod +x docker-entrypoint.sh

USER node

EXPOSE 8080

ENTRYPOINT ["/usr/bin/dumb-init", "--", "./docker-entrypoint.sh"]
