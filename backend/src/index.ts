import { buildApp } from './app.js';
import { config } from './config/env.js';
import { AdminService } from './modules/admin/admin.service.js';
import { PlansService } from './modules/plans/plans.service.js';

function assertDeploymentSafety() {
  if (!config.STAGING_MODE) return;

  if (config.NODE_ENV !== 'production') {
    throw new Error('Staging must use NODE_ENV=production so Google tokens are genuinely verified.');
  }

  const expectedEndpoint = config.STAGING_DATABASE_ENDPOINT_ID.trim();
  if (!expectedEndpoint || !config.DATABASE_URL.includes(expectedEndpoint)) {
    throw new Error('Staging DATABASE_URL does not match the configured staging database endpoint identifier.');
  }

  if (config.PAYMENT_EXTERNAL_HANDOFF_ENABLED) {
    throw new Error(
      'Staging external payment handoff must remain disabled until an isolated provider sandbox/test merchant is explicitly reviewed.'
    );
  }

}

async function start() {
  try {
    assertDeploymentSafety();
    const app = await buildApp();
    const port = Number(process.env.PORT || 10000);
    const host = '0.0.0.0';

    await app.listen({ port, host });
    console.log(`=======================================================`);
    console.log(`🚀 Ride Boss Phase 2 Backend Server Active`);
    console.log(`📡 URL: http://${host}:${port}`);
    console.log(`🛡 Environment: ${config.NODE_ENV}`);
    console.log(`💳 UPI Mode: MANUAL`);
    console.log(`=======================================================`);

    try {
      await PlansService.seedDefaultPlansIfEmpty();
    } catch (error) {
      const safeError = error instanceof Error
        ? `${error.name}: ${error.message}`
        : 'UnknownError: membership plan bootstrap failed';
      console.error('Membership plan startup bootstrap failed:', safeError);
    }

    // Preserve the existing production bootstrap. Staging deliberately does not
    // auto-create a password admin; Owner/Admin provisioning is a separate step.
    if (!config.STAGING_MODE) {
      AdminService.syncSuperAdminFromEnv().catch((e) => {
        console.warn('Super Admin startup sync warning:', e.message);
      });
    }
  } catch (err) {
    console.error('Fatal Server Startup Error:', err);
    process.exit(1);
  }
}

start();
