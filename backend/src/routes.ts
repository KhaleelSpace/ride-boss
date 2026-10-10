import fs from 'fs';
import path from 'path';
import { FastifyInstance } from 'fastify';
import { AuthController } from './modules/auth/auth.controller.js';
import { DeviceController } from './modules/device/device.controller.js';
import { PlansController } from './modules/plans/plans.controller.js';
import { MembershipController } from './modules/membership/membership.controller.js';
import { PaymentController } from './modules/payment/payment.controller.js';
import { ConfigController } from './modules/config/config.controller.js';
import { AdminController } from './modules/admin/admin.controller.js';
import { FreeTrialController } from './modules/trial/free-trial.controller.js';
import { UserDataController } from './modules/user-data/user-data.controller.js';
import { verifyUserAuth } from './middleware/auth.middleware.js';
import { verifyAdminAuth } from './middleware/admin.middleware.js';
import { AdminRole } from './types/index.js';
import { config } from './config/env.js';
import { ReleaseService } from './modules/release/release.service.js';
import { ReleaseController } from './modules/release/release.controller.js';


function getRideBossReleaseInfo() {
  const candidates = [
    path.resolve(process.cwd(), 'release-version.properties'),
    path.resolve(process.cwd(), '../release-version.properties'),
    path.resolve(process.cwd(), '../../release-version.properties'),
  ];

  let raw = '';
  for (const candidate of candidates) {
    if (fs.existsSync(candidate)) {
      raw = fs.readFileSync(candidate, 'utf8');
      break;
    }
  }

  const values = new Map<string, string>();
  for (const line of raw.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#') || !trimmed.includes('=')) continue;
    const [key, ...rest] = trimmed.split('=');
    values.set(key.trim(), rest.join('=').trim());
  }

  const versionCode = Number(values.get('VERSION_CODE') || '1');
  const versionName = values.get('VERSION_NAME') || '1.0';
  const releaseDate = values.get('RELEASE_DATE') || '';

  return {
    appName: 'Ride Boss',
    versionCode,
    versionName,
    releaseDate,
    fileName: 'RideBoss.apk',
  };
}

export async function registerRoutes(app: FastifyInstance) {
  // Health & Info Check
  app.get('/health', async () => ({ status: 'ok' }));

  app.get('/download', async (_req, reply) => {
    const published = await ReleaseService.getPublicRelease();
    const apkUrl = published?.artifactUrl || config.APK_DOWNLOAD_URL.trim();
    if (!apkUrl) {
      return reply.status(503).send({ success: false, message: 'Ride Boss APK download is not configured yet.' });
    }

    const driveMatch = apkUrl.match(/^https:\/\/drive\.google\.com\/file\/d\/([^/]+)\//);
    const downloadUrl = driveMatch
      ? `https://drive.google.com/uc?export=download&id=${encodeURIComponent(driveMatch[1])}`
      : apkUrl;

    return reply.redirect(downloadUrl);
  });


  app.get('/release-info', async () => {
    const published = await ReleaseService.getPublicRelease();
    const release = published ? {
      appName: 'Ride Boss', versionCode: published.versionCode,
      versionName: published.versionName, releaseDate: published.publishedAt?.toISOString().slice(0, 10) || '',
      fileName: 'RideBoss.apk',
    } : getRideBossReleaseInfo();
    return {
      ...release,
      downloadUrl: '/download',
      releasePageUrl: '/release',
    };
  });

  app.get('/release', async (_req, reply) => {
    const published = await ReleaseService.getPublicRelease();
    const release = published ? {
      appName: 'Ride Boss', versionCode: published.versionCode,
      versionName: published.versionName, releaseDate: published.publishedAt?.toISOString().slice(0, 10) || '',
      fileName: 'RideBoss.apk',
    } : getRideBossReleaseInfo();
    const formattedDate = release.releaseDate
      ? new Date(`${release.releaseDate}T00:00:00Z`).toLocaleDateString('en-IN', {
          day: '2-digit',
          month: 'short',
          year: 'numeric',
          timeZone: 'UTC',
        })
      : 'Latest release';

    return reply
      .type('text/html; charset=utf-8')
      .send(`<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Ride Boss — Latest App</title>
  <meta name="theme-color" content="#1E3A24">
  <style>
    *{box-sizing:border-box}body{margin:0;background:#FDFCF5;color:#191C19;font-family:Arial,sans-serif}
    .wrap{max-width:560px;margin:0 auto;padding:28px 18px 48px}
    .card{background:#fff;border:1px solid #E1E3D3;border-radius:18px;padding:22px;box-shadow:0 6px 22px rgba(0,0,0,.05)}
    .brand{font-size:28px;font-weight:800;color:#1E3A24;margin:0 0 4px}
    .sub{color:#52564C;margin:0 0 22px}
    .version{display:inline-block;background:#E8EADA;color:#1E3A24;border-radius:999px;padding:8px 12px;font-weight:700}
    .meta{margin:12px 0 22px;color:#52564C;font-size:14px}
    .btn{display:block;text-align:center;text-decoration:none;background:#386B40;color:white;padding:14px 18px;border-radius:12px;font-weight:800}
    .note{font-size:13px;color:#52564C;margin-top:16px;line-height:1.5}
  </style>
</head>
<body>
  <main class="wrap">
    <section class="card">
      <h1 class="brand">Ride Boss</h1>
      <p class="sub">Latest official Android release</p>
      <div class="version">Ride Boss v${release.versionName}</div>
      <div class="meta">Updated: ${formattedDate}<br>File: ${release.fileName}</div>
      <a class="btn" href="/download">DOWNLOAD LATEST APP</a>
      <p class="note">This page always shows the current customer release. The download button keeps the same permanent link while the app version changes with each approved release.</p>
    </section>
  </main>
</body>
</html>`);
  });

  // Web Admin Panel & PWA Routes
  app.get('/admin', async (_req, reply) => {
    return reply.sendFile('index.html');
  });
  app.get('/admin/', async (_req, reply) => {
    return reply.sendFile('index.html');
  });
  app.get('/admin/*', async (req, reply) => {
    const wildcard = (req.params as any)['*'];
    const staticFiles = [
      'admin.js',
      'manifest.json',
      'sw.js',
      'icon-192.png',
      'icon-512.png',
      'icon.svg',
      'favicon.ico',
    ];
    if (staticFiles.includes(wildcard)) {
      return reply.sendFile(wildcard);
    }
    return reply.sendFile('index.html');
  });

  // API v1 Namespace
  app.register(async (api) => {
    // -------------------------------------------------------------
    // Health & Public Endpoints
    // -------------------------------------------------------------
    api.get('/health', async () => ({ status: 'ok' }));
    api.get('/app-config', ConfigController.getAppConfig);
    api.get('/announcements/active', ConfigController.getActiveAnnouncements);
    api.get('/plans', PlansController.getPublicPlans);

    // -------------------------------------------------------------
    // Authentication (Google & Session)
    // -------------------------------------------------------------
    api.post('/auth/google', AuthController.loginWithGoogle);
    api.post('/auth/refresh', AuthController.refreshSession);
    api.post('/auth/logout', { preHandler: [verifyUserAuth] }, AuthController.logout);
    api.get('/me', { preHandler: [verifyUserAuth] }, AuthController.getMe);
    api.patch('/me', { preHandler: [verifyUserAuth] }, AuthController.updateProfile);
    api.patch('/profile', { preHandler: [verifyUserAuth] }, AuthController.updateProfile);
    api.put('/profile', { preHandler: [verifyUserAuth] }, AuthController.updateProfile);

    // -------------------------------------------------------------
    // Per-user settings backup / restore
    // -------------------------------------------------------------
    api.get('/user-data', { preHandler: [verifyUserAuth] }, UserDataController.getBackup);
    api.put('/user-data', { preHandler: [verifyUserAuth] }, UserDataController.saveBackup);

    // -------------------------------------------------------------
    // Device Management
    // -------------------------------------------------------------
    api.post('/device/register', { preHandler: [verifyUserAuth] }, DeviceController.registerDevice);
    api.get('/device/status', { preHandler: [verifyUserAuth] }, DeviceController.getDeviceStatus);
    api.post('/device/app-version', { preHandler: [verifyUserAuth] }, DeviceController.reportAppVersion);

    // -------------------------------------------------------------
    // Membership
    // -------------------------------------------------------------
    api.get('/membership', { preHandler: [verifyUserAuth] }, MembershipController.getMembership);
    api.get('/membership/me', { preHandler: [verifyUserAuth] }, MembershipController.getMembership);

    // -------------------------------------------------------------
    // One-Day Free Trial (separate from payments)
    // -------------------------------------------------------------
    api.get('/free-trial/status', { preHandler: [verifyUserAuth] }, FreeTrialController.getStatus);
    api.post('/free-trial/start', { preHandler: [verifyUserAuth] }, FreeTrialController.start);

    // -------------------------------------------------------------
    // Payments
    // -------------------------------------------------------------
    api.post('/payments/create-order', { preHandler: [verifyUserAuth] }, PaymentController.createOrder);
    api.get('/payments/:orderId/status', { preHandler: [verifyUserAuth] }, PaymentController.getPaymentStatus);
    api.post('/payments/:orderId/submit-utr', { preHandler: [verifyUserAuth] }, PaymentController.submitUtr);
    api.post('/payments/:orderId/utr', { preHandler: [verifyUserAuth] }, PaymentController.submitUtr);
    api.get('/payments/history', { preHandler: [verifyUserAuth] }, PaymentController.getPaymentHistory);

    // PhonePe Webhook Endpoint
    api.post('/webhooks/phonepe', PaymentController.handleWebhook);

    // -------------------------------------------------------------
    // Admin Authentication & Operations
    // -------------------------------------------------------------
    api.post('/admin/auth/login', AdminController.login);
    api.post('/admin/auth/logout', AdminController.logout);
    api.post('/admin/auth/change-password', { preHandler: [verifyAdminAuth()] }, AdminController.changePassword);

    // Protected Admin Routes
    api.get('/admin/dashboard', { preHandler: [verifyAdminAuth()] }, AdminController.getDashboardMetrics);
    api.get('/admin/releases', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, ReleaseController.overview);
    api.post('/admin/releases/prepare', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, ReleaseController.prepare);
    api.post('/admin/releases/publish', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, ReleaseController.publish);
    api.post('/admin/releases/mandatory', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, ReleaseController.mandatory);
    api.get('/admin/users', { preHandler: [verifyAdminAuth()] }, AdminController.getUsers);
    api.get('/admin/customer-app-versions', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.getCustomerAppVersions);
    api.get('/admin/users/:userId', { preHandler: [verifyAdminAuth()] }, AdminController.getUserDetails);
    api.patch('/admin/users/:userId/status', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.updateUserStatus);
    api.post('/admin/users/:userId/reset-device', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.resetUserDevice);
    api.post('/admin/devices/:deviceId/admin-test-device', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, AdminController.setAdminTestDevice);
    api.post('/admin/users/:userId/grant-membership', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.grantMembershipOverride);
    api.post('/admin/users/:userId/grant-lifetime-free', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.grantLifetimeFree);
    api.post('/admin/users/:userId/revoke-lifetime-free', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.revokeLifetimeFree);

    // Plans Admin
    api.get('/admin/plans', { preHandler: [verifyAdminAuth()] }, AdminController.getPlansAdmin);
    api.post('/admin/plans', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.createPlan);
    api.put('/admin/plans/:planId', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.updatePlan);

    // Payments Admin
    api.get('/admin/payments', { preHandler: [verifyAdminAuth()] }, AdminController.getPayments);
    api.post('/admin/payments/:orderId/approve', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.approvePayment);
    api.post('/admin/payments/:orderId/reject', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.rejectPayment);
    api.post('/admin/payments/:orderId/archive', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.archivePayment);
    api.post('/admin/payments/:orderId/restore', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.restoreArchivedPayment);
    api.post('/admin/payments/:orderId/recheck', { preHandler: [verifyAdminAuth()] }, AdminController.recheckPayment);

    // Configuration & Flags Admin
    api.put('/admin/app-config', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, AdminController.updateAppConfig);
    api.get('/admin/feature-flags', { preHandler: [verifyAdminAuth()] }, AdminController.getFeatureFlags);
    api.post('/admin/feature-flags/:key/toggle', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, AdminController.toggleFeatureFlag);

    // Announcements Admin
    api.get('/admin/announcements', { preHandler: [verifyAdminAuth()] }, AdminController.getAnnouncements);
    api.post('/admin/announcements', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.createAnnouncement);
    api.put('/admin/announcements/:id', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.updateAnnouncement);
    api.delete('/admin/announcements/:id', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.deleteAnnouncement);

    // Audit Logs (Super Admin & Admin)
    api.get('/admin/audit-logs', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.getAuditLogs);
  }, { prefix: '/api/v1' });
}
