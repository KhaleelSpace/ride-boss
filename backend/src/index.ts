import { buildApp } from './app.js';
import { config } from './config/env.js';
import { AdminService } from './modules/admin/admin.service.js';

async function start() {
  try {
    const app = await buildApp();
    const port = Number(process.env.PORT || 10000);
    const host = '0.0.0.0';

    await app.listen({ port, host });
    console.log(`=======================================================`);
    console.log(`🚀 Ride Boss Phase 2 Backend Server Active`);
    console.log(`📡 URL: http://${host}:${port}`);
    console.log(`🛡 Environment: ${config.NODE_ENV}`);
    console.log(`💳 UPI Mode: MANUAL (UPI ID: ${config.PAYMENT_UPI_ID})`);
    console.log(`=======================================================`);

    // Safely sync Super Admin credentials from Render environment variables
    AdminService.syncSuperAdminFromEnv().catch((e) => {
      console.warn('Super Admin startup sync warning:', e.message);
    });
  } catch (err) {
    console.error('Fatal Server Startup Error:', err);
    process.exit(1);
  }
}

start();
