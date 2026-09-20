import { FastifyInstance } from 'fastify';
import { AuthController } from './modules/auth/auth.controller.js';
import { DeviceController } from './modules/device/device.controller.js';
import { PlansController } from './modules/plans/plans.controller.js';
import { MembershipController } from './modules/membership/membership.controller.js';
import { PaymentController } from './modules/payment/payment.controller.js';
import { ConfigController } from './modules/config/config.controller.js';
import { AdminController } from './modules/admin/admin.controller.js';
import { verifyUserAuth } from './middleware/auth.middleware.js';
import { verifyAdminAuth } from './middleware/admin.middleware.js';
import { AdminRole } from './types/index.js';
import { config } from './config/env.js';
import { config } from './config/env.js';

export async function registerRoutes(app: FastifyInstance) {
  // Health & Info Check
  app.get('/health', async () => ({ status: 'ok' }));

  // Stable customer APK download link. The destination can be changed in Render
  // without changing the URL customers receive.
  app.get('/download', async (_req, reply) => {
    const apkUrl = config.APK_DOWNLOAD_URL.trim();
    if (!apkUrl) {
      return reply
        .status(503)
        .type('text/html; charset=utf-8')
        .send('<h2>Ride Boss download is temporarily unavailable.</h2><p>Please contact Ride Boss support for the latest APK.</p>');
    }
    return reply.redirect(apkUrl);
  });

  app.get('/download', async (_req, reply) => {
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
