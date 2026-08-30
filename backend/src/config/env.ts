import dotenv from 'dotenv';
import path from 'path';
import { z } from 'zod';

dotenv.config();
dotenv.config({ path: path.resolve(process.cwd(), 'backend/.env') });
dotenv.config({ path: path.resolve(process.cwd(), '.env') });

// In Cloud Run or production container, respect standard PORT (default 8080)
const envPort = process.env.PORT ? parseInt(process.env.PORT, 10) : 8080;
const defaultPort = process.env.APP_PORT ? parseInt(process.env.APP_PORT, 10) : envPort;

const envInput = { ...process.env };
// Allow Nginx override only if NGINX_PORT is explicitly configured separately
if (process.env.NGINX_PORT && envInput.PORT === process.env.NGINX_PORT) {
  envInput.PORT = String(process.env.DEFAULT_APP_PORT || 3000);
}

const envSchema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  PORT: z.coerce.number().default(defaultPort),
  HOST: z.string().default('0.0.0.0'),
  APP_BASE_URL: z.string().default(`http://localhost:${defaultPort}`),

  // Database
  DATABASE_URL: z.string().default('postgresql://postgres:postgres@localhost:5432/rideboss?schema=public'),

  // JWT & Security Secrets
  JWT_ACCESS_SECRET: z.string().min(16).default('rideboss-access-secret-key-32-chars-min'),
  JWT_REFRESH_SECRET: z.string().min(16).default('rideboss-refresh-secret-key-32-chars-min'),
  ADMIN_SESSION_SECRET: z.string().min(16).default('rideboss-admin-session-cookie-secret-min'),

  // Initial Admin
  ADMIN_INITIAL_EMAIL: z.string().email().default('admin@rideboss.app'),
  ADMIN_INITIAL_PASSWORD: z.string().min(8).default('ChangeMeImmediately123!'),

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

