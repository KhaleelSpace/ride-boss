import { FastifyInstance } from 'fastify';
import { AuthController } from './modules/auth/auth.controller.js';
import { DeviceController } from './modules/device/device.controller.js';
import { PlansController } from './modules/plans/plans.controller.js';
import { MembershipController } from './modules/membership/membership.controller.js';
import { PaymentController } from './modules/payment/payment.controller.js';
import { ManualPaymentVerificationController } from './modules/payment/manual-payment-verification.controller.js';
import { ConfigController } from './modules/config/config.controller.js';
import { AdminController } from './modules/admin/admin.controller.js';
import { PaymentAdminAuthController } from './modules/admin/payment-admin-auth.controller.js';
import { verifyUserAuth } from './middleware/auth.middleware.js';
import { verifyAdminAuth } from './middleware/admin.middleware.js';
import { verifyPaymentAdminAuth } from './middleware/payment-admin.middleware.js';
import { preventPaymentRecoveryGrant } from './middleware/payment-recovery.middleware.js';
import { AdminRole } from './types/index.js';

export async function registerRoutes(app: FastifyInstance) {
  app.get('/health', async () => ({ status: 'ok' }));

  app.get('/admin', async (_req, reply) => reply.sendFile('index.html'));
  app.get('/admin/', async (_req, reply) => reply.sendFile('index.html'));
  app.get('/admin/payment-review', async (_req, reply) => reply.sendFile('payment-review.html'));
  app.get('/admin/*', async (req, reply) => {
    const wildcard = (req.params as any)['*'];
    const staticFiles = [
      'admin.js',
      'payment-review.html',
      'manifest.json',
      'sw.js',
      'icon-192.png',
      'icon-512.png',
      'icon.svg',
      'favicon.ico',
    ];
    if (staticFiles.includes(wildcard)) return reply.sendFile(wildcard);
    return reply.sendFile('index.html');
  });

  app.register(async (api) => {
    api.get('/health', async () => ({ status: 'ok' }));
    api.get('/app-config', ConfigController.getAppConfig);
    api.get('/announcements/active', ConfigController.getActiveAnnouncements);
    api.get('/plans', PlansController.getPublicPlans);

    api.post('/auth/google', AuthController.loginWithGoogle);
    api.post('/auth/refresh', AuthController.refreshSession);
    api.post('/auth/logout', { preHandler: [verifyUserAuth] }, AuthController.logout);
    api.get('/me', { preHandler: [verifyUserAuth] }, AuthController.getMe);
    api.patch('/me', { preHandler: [verifyUserAuth] }, AuthController.updateProfile);
    api.patch('/profile', { preHandler: [verifyUserAuth] }, AuthController.updateProfile);
    api.put('/profile', { preHandler: [verifyUserAuth] }, AuthController.updateProfile);

    api.post('/device/register', { preHandler: [verifyUserAuth] }, DeviceController.registerDevice);
    api.get('/device/status', { preHandler: [verifyUserAuth] }, DeviceController.getDeviceStatus);

    api.get('/membership', { preHandler: [verifyUserAuth] }, MembershipController.getMembership);
    api.get('/membership/me', { preHandler: [verifyUserAuth] }, MembershipController.getMembership);

    api.post('/payments/create-order', { preHandler: [verifyUserAuth] }, PaymentController.createOrder);
    api.get('/payments/:orderId/status', { preHandler: [verifyUserAuth] }, PaymentController.getPaymentStatus);
    api.post(
      '/payments/:orderId/submit-utr',
      {
        preHandler: [verifyUserAuth],
        config: { rateLimit: { max: 6, timeWindow: '10 minutes' } },
      },
      PaymentController.submitUtr
    );
    api.post(
      '/payments/:orderId/utr',
      {
        preHandler: [verifyUserAuth],
        config: { rateLimit: { max: 6, timeWindow: '10 minutes' } },
      },
      PaymentController.submitUtr
    );
    api.get('/payments/history', { preHandler: [verifyUserAuth] }, PaymentController.getPaymentHistory);
    api.post('/webhooks/phonepe', PaymentController.handleWebhook);

    api.get('/admin/auth/google-config', PaymentAdminAuthController.googleConfig);
    api.post('/admin/auth/google', PaymentAdminAuthController.loginWithGoogle);
    api.post('/admin/auth/login', AdminController.login);
    api.post('/admin/auth/logout', AdminController.logout);
    api.post('/admin/auth/change-password', { preHandler: [verifyAdminAuth()] }, AdminController.changePassword);

    api.get('/admin/payment-access', { preHandler: [verifyPaymentAdminAuth()] }, PaymentAdminAuthController.getAccess);

    api.get('/admin/dashboard', { preHandler: [verifyAdminAuth()] }, AdminController.getDashboardMetrics);
    api.get('/admin/users', { preHandler: [verifyAdminAuth()] }, AdminController.getUsers);
    api.get('/admin/users/:userId', { preHandler: [verifyAdminAuth()] }, AdminController.getUserDetails);
    api.patch('/admin/users/:userId/status', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.updateUserStatus);
    api.post('/admin/users/:userId/reset-device', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.resetUserDevice);
    api.post(
      '/admin/users/:userId/grant-membership',
      { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN]), preventPaymentRecoveryGrant] },
      AdminController.grantMembershipOverride
    );
    api.post('/admin/users/:userId/grant-lifetime-free', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.grantLifetimeFree);
    api.post('/admin/users/:userId/revoke-lifetime-free', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.revokeLifetimeFree);

    api.get('/admin/plans', { preHandler: [verifyAdminAuth()] }, AdminController.getPlansAdmin);
    api.post('/admin/plans', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.createPlan);
    api.put('/admin/plans/:planId', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.updatePlan);

    const paymentAdminGuard = verifyPaymentAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN]);
    api.get('/admin/payments', { preHandler: [paymentAdminGuard] }, ManualPaymentVerificationController.getPayments);
    api.get('/admin/payments/:orderId/reconciliation', { preHandler: [paymentAdminGuard] }, ManualPaymentVerificationController.getReconciliation);
    api.post('/admin/payments/:orderId/approve', { preHandler: [paymentAdminGuard] }, ManualPaymentVerificationController.approvePayment);
    api.post('/admin/payments/:orderId/reject', { preHandler: [paymentAdminGuard] }, ManualPaymentVerificationController.rejectPayment);
    api.post('/admin/payments/:orderId/recheck', { preHandler: [paymentAdminGuard] }, AdminController.recheckPayment);

    api.put('/admin/app-config', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, AdminController.updateAppConfig);
    api.get('/admin/feature-flags', { preHandler: [verifyAdminAuth()] }, AdminController.getFeatureFlags);
    api.post('/admin/feature-flags/:key/toggle', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN])] }, AdminController.toggleFeatureFlag);

    api.get('/admin/announcements', { preHandler: [verifyAdminAuth()] }, AdminController.getAnnouncements);
    api.post('/admin/announcements', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.createAnnouncement);
    api.put('/admin/announcements/:id', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.updateAnnouncement);
    api.delete('/admin/announcements/:id', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.deleteAnnouncement);

    api.get('/admin/audit-logs', { preHandler: [verifyAdminAuth([AdminRole.SUPER_ADMIN, AdminRole.ADMIN])] }, AdminController.getAuditLogs);
  }, { prefix: '/api/v1' });
}
