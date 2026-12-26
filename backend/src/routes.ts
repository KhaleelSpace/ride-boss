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
import { WebAuthController } from './modules/web-auth/web-auth.controller.js';
import { WebUserDataController } from './modules/web-user-data/web-user-data.controller.js';
import { verifyWebOrigin, verifyWebReadOrigin, verifyWebSession } from './middleware/web-auth.middleware.js';



import { getRideBossReleaseInfo } from './modules/release/release-info.js';
export async function registerRoutes(app: FastifyInstance) {
  // Health & Info Check
  app.get('/health', async () => ({ status: 'ok' }));

  app.get('/download', async (_req, reply) => {
    reply.header('Cache-Control', 'no-store');
    const apkUrl = config.APK_DOWNLOAD_URL.trim();
    if (!apkUrl) {
      return reply.status(503).send({ success: false, message: 'Ride Boss APK download is not configured yet.' });
    }

    const driveMatch = apkUrl.match(/^https:\/\/drive\.google\.com\/file\/d\/([^/]+)\//);
    const downloadUrl = driveMatch
      ? `https://drive.google.com/uc?export=download&id=${encodeURIComponent(driveMatch[1])}`
      : apkUrl;

    return reply.redirect(downloadUrl);
  });


  app.get('/release-info', async (_req, reply) => {
    reply.header('Cache-Control', 'no-store');
    const release = getRideBossReleaseInfo();
    return {
      ...release,
      downloadUrl: '/download',
      releasePageUrl: '/release',
      archiveUrl: config.APK_RELEASE_SITE_URL.trim() || null,
    };
  });

  app.get('/release', async (_req, reply) => {
    reply.header('Cache-Control', 'no-store');
    const release = getRideBossReleaseInfo();
    const formattedDate = release.releaseDate
      ? new Date(`${release.releaseDate}T00:00:00Z`).toLocaleDateString('en-IN', {
          day: '2-digit',
          month: 'short',
          year: 'numeric',
          timeZone: 'UTC',
        })
      : 'Release date unavailable';
    const formatBytes = (bytes?: number) => {
      if (!bytes || !Number.isFinite(bytes) || bytes <= 0) return 'Size not recorded';
      const mb = bytes / (1024 * 1024);
      return mb >= 10 ? `${mb.toFixed(1)} MB` : `${mb.toFixed(2)} MB`;
    };
    const apkVerified = Boolean(
      release.sha256 &&
      release.buildStatus === 'success' &&
      release.signingStatus === 'verified' &&
      release.publicDownloadStatus === 'verified',
    );
    const statusLabel = apkVerified ? 'GREEN — APK Verified' : 'Verification record pending';
    const statusClass = apkVerified ? 'status verified' : 'status pending';
    const buildStatus = release.buildStatus === 'success' ? 'Successful' : 'Not yet recorded';
    const signingStatus = release.signingStatus === 'verified' ? 'Verified' : 'Not yet verified';
    const downloadStatus = release.publicDownloadStatus === 'verified' ? 'Verified' : 'Not yet verified';
    const buildNumber = release.sourceRunNumber ? `#${release.sourceRunNumber}` : 'Not recorded';
    const archiveUrl = /^https:\/\/[a-z0-9.-]+(?::\d+)?(?:\/[^\s"'<>]*)?$/i.test(config.APK_RELEASE_SITE_URL.trim())
      ? config.APK_RELEASE_SITE_URL.trim()
      : '';
    const archiveLink = archiveUrl
      ? `<p class="note"><a href="${archiveUrl}" rel="nofollow">Browse previous Ride Boss releases</a></p>`
      : '';
    // release.versionName is validated against a strict numeric version format by the metadata reader.
    const versionName = release.versionName;

    return reply
      .type('text/html; charset=utf-8')
      .send(`<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="theme-color" content="#080b09">
  <meta name="description" content="Official Ride Boss Android APK download and release verification status.">
  <title>Ride Boss — Official APK Download</title>
  <style>
    *{box-sizing:border-box}
    body{margin:0;min-height:100vh;background:#080b09;color:#f3f5f3;font-family:Arial,Helvetica,sans-serif}
    .wrap{width:min(100%,850px);margin:0 auto;padding:48px 24px 56px}
    .eyebrow{display:inline-flex;align-items:center;gap:8px;padding:7px 11px;border-radius:999px;font-size:12px;font-weight:800;letter-spacing:.02em}
    .status{margin:0 0 18px}
    .verified{background:#103d25;color:#39d477}
    .pending{background:#382d13;color:#f2c45e}
    .card{background:#101412;border:1px solid #28332d;border-radius:16px;padding:18px 16px 16px;box-shadow:0 18px 55px rgba(0,0,0,.24)}
    .brand{font-size:18px;font-weight:800;margin:0 0 16px;color:#f5f7f5}
    .version{font-size:clamp(23px,4vw,28px);font-weight:800;color:#36c878;margin:0 0 16px;line-height:1.2}
    .details{display:grid;gap:12px;margin:0 0 18px}
    .detail{font-size:15px;line-height:1.4;color:#e3e8e4}
    .detail strong{font-weight:800;color:#f4f6f4}
    .download{display:flex;justify-content:center;align-items:center;gap:10px;width:100%;min-height:48px;padding:13px 18px;border-radius:999px;background:#f2f2f2;color:#101210;text-decoration:none;font-weight:800;text-align:center}
    .download:hover{background:#fff}
    .download:focus-visible{outline:3px solid #36c878;outline-offset:3px}
    .file{font-size:12px;color:#b9c1bb;margin:12px 0 0;overflow-wrap:anywhere}
    .note{font-size:13px;line-height:1.55;color:#aab4ad;margin:18px 2px 0}
    .verified-note{color:#55d98b}
    @media(max-width:520px){.wrap{padding:32px 16px}.card{padding:17px 14px}.detail{font-size:14px}}
  </style>
</head>
<body>
  <main class="wrap">
    <div class="${statusClass} eyebrow" role="status">${statusLabel}</div>
    <section class="card" aria-labelledby="release-title">
      <h1 id="release-title" class="brand">Ride Boss</h1>
      <p class="version">Version ${versionName}</p>
      <div class="details">
        <div class="detail"><strong>Version Code:</strong> ${release.versionCode}</div>
        <div class="detail"><strong>Latest Build:</strong> ${buildNumber}</div>
        <div class="detail"><strong>Build Status:</strong> ${buildStatus}</div>
        <div class="detail"><strong>Signing:</strong> ${signingStatus}</div>
        <div class="detail"><strong>Public Download:</strong> ${downloadStatus}</div>
        <div class="detail"><strong>Release Date:</strong> ${formattedDate}</div>
      </div>
      <a class="download" href="/download" rel="nofollow">
        <span aria-hidden="true">⇩</span>
        Download Ride Boss APK
      </a>
      <p class="file">File: ${release.fileName} · ${formatBytes(release.apkSizeBytes)}</p>
    </section>
    <p class="note ${apkVerified ? 'verified-note' : ''}">
      ${apkVerified
        ? 'This is the verified official Ride Boss customer APK. The signature and the file served by the permanent download link were checked against the published release checksum.'
        : 'This page shows the last recorded customer release. The green verification status appears only after the signed APK and the actual public download have both passed verification.'}
      The download button keeps the same permanent customer link when a new approved release is published.
    </p>
    ${archiveLink}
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

  app.get('/driver-portal', async (_req, reply) => {
    return reply.sendFile('driver-portal.html');
  });
  app.get('/driver-portal/', async (_req, reply) => {
    return reply.sendFile('driver-portal.html');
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
    api.get('/web/auth/config', async (_req, reply) => {
      reply.header('Cache-Control', 'no-store');
      return reply.send({
        success: true,
        data: { googleClientId: config.GOOGLE_WEB_CLIENT_ID },
      });
    });
    api.post('/web/auth/google', { preHandler: [verifyWebOrigin] }, WebAuthController.loginWithGoogle);
    api.get('/web/auth/me', { preHandler: [verifyWebReadOrigin, verifyWebSession] }, WebAuthController.getMe);
    api.post('/web/auth/logout', { preHandler: [verifyWebOrigin, verifyWebSession] }, WebAuthController.logout);
    api.get('/web/user-data', { preHandler: [verifyWebReadOrigin, verifyWebSession] }, WebUserDataController.getBackup);
    api.put('/web/user-data', { preHandler: [verifyWebOrigin, verifyWebSession] }, WebUserDataController.saveBackup);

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
    api.get('/admin/users', { preHandler: [verifyAdminAuth()] }, AdminController.getUsers);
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
