import fastify, { FastifyInstance } from 'fastify';
import cors from '@fastify/cors';
import helmet from '@fastify/helmet';
import jwt from '@fastify/jwt';
import rateLimit from '@fastify/rate-limit';
import fastifyStatic from '@fastify/static';
import path from 'path';
import { fileURLToPath } from 'url';
import { config } from './config/env.js';
import { registerRoutes } from './routes.js';
import { ErrorCodes } from './types/index.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

export async function buildApp(): Promise<FastifyInstance> {
  const app = fastify({
    logger: config.NODE_ENV === 'development',
    trustProxy: true,
  });

  // Security Headers
  await app.register(helmet, {
    contentSecurityPolicy: false, // Allows React admin SPA embedding if needed
    crossOriginOpenerPolicy: { policy: 'same-origin-allow-popups' },
  });

  // Serve Web Admin Panel
  const publicDir = path.resolve(__dirname, '../public');
  await app.register(fastifyStatic, {
    root: publicDir,
    prefix: '/',
  });

  // CORS for Mobile Android app and Web Admin Panel
  await app.register(cors, {
    origin: true,
    credentials: true,
    methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'],
    allowedHeaders: ['Content-Type', 'Authorization', 'X-Verify', 'X-Installation-Uuid'],
  });

  // Rate Limiting (Protection against brute force & DDoS)
  await app.register(rateLimit, {
    max: 120,
    timeWindow: '1 minute',
  });

  // JWT Plugin
  await app.register(jwt, {
    secret: config.JWT_ACCESS_SECRET,
  });

  // Cookie Support Hook
  app.addHook('onRequest', async (req) => {
    const cookieHeader = req.headers.cookie;
    (req as any).cookies = {};
    if (cookieHeader) {
      const parts = cookieHeader.split(';');
      for (const part of parts) {
        const [k, v] = part.trim().split('=');
        if (k && v) {
          (req as any).cookies[k] = decodeURIComponent(v);
        }
      }
    }
  });

  // Helper on reply to set cookie
  app.decorateReply('setCookie', function (this: any, name: string, value: string, options: any = {}) {
    let cookieStr = `${name}=${encodeURIComponent(value)}; Path=${options.path || '/'}`;
    if (options.httpOnly) cookieStr += '; HttpOnly';
    if (options.secure) cookieStr += '; Secure';
    if (options.sameSite) cookieStr += `; SameSite=${options.sameSite}`;
    if (options.maxAge) cookieStr += `; Max-Age=${options.maxAge}`;
    this.header('Set-Cookie', cookieStr);
  });

  app.decorateReply('clearCookie', function (this: any, name: string, options: any = {}) {
    this.header('Set-Cookie', `${name}=; Path=${options.path || '/'}; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT`);
  });

  // Global Error Handler
  app.setErrorHandler((error, _request, reply) => {
    if (error.validation) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: error.message,
          details: error.validation,
        },
      });
    }

    return reply.status(error.statusCode || 500).send({
      success: false,
      error: {
        code: (error as any).code || ErrorCodes.INTERNAL_ERROR,
        message: error.message || 'An unexpected server error occurred',
      },
    });
  });

  // Register All Routes
  await registerRoutes(app);

  return app;
}
