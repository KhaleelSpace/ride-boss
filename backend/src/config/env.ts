import dotenv from 'dotenv';
import path from 'path';
import { z } from 'zod';

dotenv.config();
dotenv.config({ path: path.resolve(process.cwd(), 'backend/.env') });
dotenv.config({ path: path.resolve(process.cwd(), '.env') });

// Render / Container Port and Host configuration (Host 0.0.0.0, default Render port 10000)
const defaultPort = Number(process.env.PORT || 10000);
const defaultHost = '0.0.0.0';

const envInput = { ...process.env };
if (!envInput.PORT) {
  envInput.PORT = String(defaultPort);
}
if (!envInput.HOST) {
  envInput.HOST = defaultHost;
}

const envSchema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  PORT: z.coerce.number().default(defaultPort),
  HOST: z.string().default(defaultHost),
  APP_BASE_URL: z.string().default(`http://localhost:${defaultPort}`),
  APK_DOWNLOAD_URL: z.string().default(''),
  APK_RELEASE_SITE_URL: z.string().default(''),

  // Database
  DATABASE_URL: z.string().default('postgresql://postgres:postgres@localhost:5432/rideboss?schema=public'),

  // JWT & Security Secrets
  JWT_ACCESS_SECRET: z.string().min(16).default('rideboss-access-secret-key-32-chars-min'),
  JWT_REFRESH_SECRET: z.string().min(16).default('rideboss-refresh-secret-key-32-chars-min'),
  ADMIN_SESSION_SECRET: z.string().min(16).default('rideboss-admin-session-cookie-secret-min'),

  // Initial Admin
  ADMIN_INITIAL_EMAIL: z.string().email().default('ridebossofficial@gmail.com'),
  ADMIN_INITIAL_NAME: z.string().min(2).default('Ride Boss Admin'),
  // Required by the seed only when no existing Admin exists; never default this secret.
  ADMIN_INITIAL_PASSWORD: z.string().optional(),
  // Internal Google account linkage for the Admin driver. This is never the public display identity.
  ADMIN_DRIVER_LOGIN_EMAIL: z.string().email().default('khaleelspace@gmail.com'),
  // Development-only owner account linking; disabled unless explicitly enabled.
  WEB_AUTH_AUTO_LINK_OWNER: z.enum(['true', 'false']).default('false').transform((value) => value === 'true'),
  // Phase 1 customer invites. Owner Admin identities are authorized separately.
  WEB_PORTAL_CUSTOMER_ALLOWLIST: z.string().default('webkaleem@gmail.com'),

  // Google OAuth Credentials
  GOOGLE_WEB_CLIENT_ID: z.string().default(''),
  GOOGLE_ANDROID_CLIENT_ID: z.string().default(''),

  // UPI & Payment Display Credentials
  PHONEPE_MERCHANT_DISPLAY_REF: z.string().default('BHARATPE2U0J0T1J8G45363@unitype'),
  PAYMENT_UPI_ID: z.string().default('BHARATPE2U0J0T1J8G45363@unitype'),
  PAYMENT_MODE: z.string().default('UPI_MANUAL'),
  PHONEPE_CLIENT_ID: z.string().default(''),
  PHONEPE_CLIENT_SECRET: z.string().default(''),
  PHONEPE_CLIENT_VERSION: z.string().default('1'),
  PHONEPE_MERCHANT_ID: z.string().default(''),
  PHONEPE_SALT_KEY: z.string().default(''),
  PHONEPE_SALT_INDEX: z.string().default('1'),
  PHONEPE_ENV: z.enum(['SANDBOX', 'PRODUCTION']).default('SANDBOX'),
  PHONEPE_CALLBACK_URL: z.string().default('http://localhost:8080/api/v1/webhooks/phonepe'),
});

export type EnvConfig = z.infer<typeof envSchema>;

export const config: EnvConfig = envSchema.parse(envInput);

// Ensure process.env has defaults populated for Prisma and libraries
if (!process.env.DATABASE_URL) {
  process.env.DATABASE_URL = config.DATABASE_URL;
}

