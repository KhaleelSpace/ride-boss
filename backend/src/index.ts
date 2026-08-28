import { buildApp } from './app.js';
import { config } from './config/env.js';

async function start() {
  try {
    const app = await buildApp();
    await app.listen({ port: config.PORT, host: config.HOST });
    console.log(`=======================================================`);
    console.log(`🚀 Ride Boss Phase 2 Backend Server Active`);
    console.log(`📡 URL: http://${config.HOST}:${config.PORT}`);
    console.log(`🛡 Environment: ${config.NODE_ENV}`);
    console.log(`💳 PhonePe Mode: ${config.PHONEPE_ENV} (Ref: ${config.PHONEPE_MERCHANT_DISPLAY_REF})`);
    console.log(`=======================================================`);
  } catch (err) {
    console.error('Fatal Server Startup Error:', err);
    process.exit(1);
  }
}

start();
