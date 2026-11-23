import { FastifyRequest, FastifyReply } from 'fastify';
import { AdminService } from './admin.service.js';
import { ErrorCodes } from '../../types/index.js';

export class AdminController {
  static async login(req: FastifyRequest, reply: FastifyReply) {
    const body = req.body as any;
    if (!body || !body.email || !body.password) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Email and password are required' },
      });
    }

    try {
      const admin = await AdminService.login(body.email, body.password, req.ip);
      const token = (req.server as any).jwt.sign(
        {
          sub: admin.id,
          email: admin.email,
          role: admin.role,
          mustChangePassword: admin.mustChangePassword,
          type: 'admin_session',
        },
        { expiresIn: '8h' }
      );

      // Set secure cookie
      (reply as any).setCookie('rideboss_admin_token', token, {
        path: '/',
        httpOnly: true,
        secure: process.env.NODE_ENV === 'production',
        sameSite: 'lax',
        maxAge: 8 * 60 * 60, // 8 hours
      });

      return reply.send({
        success: true,
        data: {
          admin,
          token, // also return in payload for API clients / bearer auth
        },
      });
    } catch (err: any) {
      return reply.status(401).send({
        success: false,
        error: { code: err.code || ErrorCodes.AUTH_REQUIRED, message: err.message || 'Login failed' },
      });
    }
  }

  static async logout(_req: FastifyRequest, reply: FastifyReply) {
    (reply as any).clearCookie('rideboss_admin_token', { path: '/' });
    return reply.send({ success: true, data: { message: 'Admin logged out' } });
  }

  static async changePassword(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const body = req.body as any;

    if (!body || !body.currentPassword || !body.newPassword) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Current and new passwords are required' },
      });
    }

    try {
      const result = await AdminService.changePassword(admin.sub, body.currentPassword, body.newPassword);
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.VALIDATION_ERROR, message: err.message },
      });
    }
  }

  static async getDashboardMetrics(_req: FastifyRequest, reply: FastifyReply) {
    const metrics = await AdminService.getDashboardMetrics();
    return reply.send({ success: true, data: metrics });
  }

  static async getUsers(req: FastifyRequest, reply: FastifyReply) {
    const query = req.query as any;
    const users = await AdminService.getUsers({
      search: query.search,
      status: query.status,
      page: query.page ? parseInt(query.page) : 1,
      limit: query.limit ? parseInt(query.limit) : 20,
    });
    return reply.send({ success: true, data: users });
  }

  static async getUserDetails(req: FastifyRequest, reply: FastifyReply) {
    const { userId } = req.params as { userId: string };
    try {
      const user = await AdminService.getUserDetails(userId);
      return reply.send({ success: true, data: user });
    } catch (err: any) {
      return reply.status(404).send({
        success: false,
        error: { code: err.code || ErrorCodes.NOT_FOUND, message: err.message },
      });
    }
  }

  static async updateUserStatus(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { userId } = req.params as { userId: string };
    const body = req.body as any;

    if (!body || !body.status || !body.reason) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Status and reason are mandatory' },
      });
    }

    try {
      const updated = await AdminService.updateUserStatus({
        adminId: admin.sub,
        userId,
        newStatus: body.status,
        reason: body.reason,
      });
      return reply.send({ success: true, data: updated });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async resetUserDevice(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { userId } = req.params as { userId: string };
    const body = req.body as any;

    if (!body || !body.reason) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Reason is required for device reset' },
      });
    }

    try {
      const result = await AdminService.resetUserDevice({
        adminId: admin.sub,
        userId,
        reason: body.reason,
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async setAdminTestDevice(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { deviceId } = req.params as { deviceId: string };
    const body = (req.body as any) || {};

    if (typeof body.enabled !== 'boolean' || !body.reason) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'enabled and reason are required',
        },
      });
    }

    try {
      const result = await AdminService.setAdminTestDevice({
        adminId: admin.sub,
        deviceId,
        enabled: body.enabled,
        reason: body.reason,
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      const statusCode = err.code === ErrorCodes.FORBIDDEN ? 403 : 400;
      return reply.status(statusCode).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async grantMembershipOverride(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { userId } = req.params as { userId: string };
    const body = req.body as any;

    if (!body || !body.durationDays || !body.reason) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'durationDays and reason are required' },
      });
    }

    try {
      const result = await AdminService.grantMembershipOverride({
        adminId: admin.sub,
        userId,
        durationDays: parseInt(body.durationDays),
        reason: body.reason,
        source: body.source || 'ADMIN',
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.VALIDATION_ERROR, message: err.message },
      });
    }
  }

  static async grantLifetimeFree(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { userId } = req.params as { userId: string };
    const body = req.body as any;

    if (!body || !body.reason) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Reason / notes are required for Lifetime Free grant' },
      });
    }

    try {
      const result = await AdminService.grantLifetimeFree({
        adminId: admin.sub,
        userId,
        reason: body.reason,
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.VALIDATION_ERROR, message: err.message },
      });
    }
  }

  static async revokeLifetimeFree(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { userId } = req.params as { userId: string };
    const body = req.body as any;

    if (!body || !body.reason) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Reason is required for membership revocation' },
      });
    }

    try {
      const result = await AdminService.revokeLifetimeFree({
        adminId: admin.sub,
        userId,
        reason: body.reason,
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.VALIDATION_ERROR, message: err.message },
      });
    }
  }

  static async getPlansAdmin(_req: FastifyRequest, reply: FastifyReply) {
    const plans = await AdminService.getPlansAdmin();
    return reply.send({ success: true, data: plans });
  }

  static async createPlan(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const body = req.body as any;

    if (!body || !body.name || body.priceRupees === undefined || !body.durationDays) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Name, priceRupees, and durationDays are required' },
      });
    }

    const plan = await AdminService.createPlan({
      adminId: admin.sub,
      name: body.name,
      priceRupees: parseFloat(body.priceRupees),
      durationDays: parseInt(body.durationDays),
      displayOrder: body.displayOrder ? parseInt(body.displayOrder) : 0,
      isEnabled: body.isEnabled !== false,
    });

    return reply.send({ success: true, data: plan });
  }

  static async updatePlan(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { planId } = req.params as { planId: string };
    const body = req.body as any;

    try {
      const updated = await AdminService.updatePlan({
        adminId: admin.sub,
        planId,
        name: body.name,
        priceRupees: body.priceRupees !== undefined ? parseFloat(body.priceRupees) : undefined,
        durationDays: body.durationDays !== undefined ? parseInt(body.durationDays) : undefined,
        displayOrder: body.displayOrder !== undefined ? parseInt(body.displayOrder) : undefined,
        isEnabled: body.isEnabled,
        isArchived: body.isArchived,
      });
      return reply.send({ success: true, data: updated });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async getPayments(req: FastifyRequest, reply: FastifyReply) {
    const query = req.query as any;
    try {
      const payments = await AdminService.getPayments({
        status: query.status,
        search: query.search,
        archived: String(query.archived || '').toLowerCase() === 'true',
        page: query.page ? parseInt(query.page) : 1,
        limit: query.limit ? parseInt(query.limit) : 20,
      });
      return reply.send({ success: true, data: payments });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.VALIDATION_ERROR, message: err.message },
      });
    }
  }

  static async approvePayment(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { orderId } = req.params as { orderId: string };
    const body = (req.body as any) || {};

    try {
      const result = await AdminService.approvePayment({
        adminId: admin.sub,
        orderId,
        utr: body.utr,
        reason: body.reason,
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async rejectPayment(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { orderId } = req.params as { orderId: string };
    const body = (req.body as any) || {};

    try {
      const result = await AdminService.rejectPayment({
        adminId: admin.sub,
        orderId,
        reason: body.reason || 'Payment details could not be verified by Admin',
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async archivePayment(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { orderId } = req.params as { orderId: string };
    const body = (req.body as any) || {};

    try {
      const result = await AdminService.archivePayment({
        adminId: admin.sub,
        orderId,
        reason: body.reason,
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async restoreArchivedPayment(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { orderId } = req.params as { orderId: string };
    const body = (req.body as any) || {};

    try {
      const result = await AdminService.restoreArchivedPayment({
        adminId: admin.sub,
        orderId,
        reason: body.reason,
      });
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async recheckPayment(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { orderId } = req.params as { orderId: string };

    try {
      const status = await AdminService.recheckPayment(admin.sub, orderId);
      return reply.send({ success: true, data: status });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message },
      });
    }
  }

  static async updateAppConfig(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const body = req.body as any;

    const maintenanceModeVal = body.maintenanceMode !== undefined ? body.maintenanceMode : body.isMaintenanceMode;
    const minVersionVal = body.minAppVersion !== undefined ? body.minAppVersion : body.minSupportedVersion;

    const updated = await AdminService.updateAppConfig({
      adminId: admin.sub,
      telegramHandle: body.telegramHandle,
      instagramHandle: body.instagramHandle,
      supportEmail: body.supportEmail,
      supportMessage: body.supportMessage,
      merchantDisplayRef: body.merchantDisplayRef,
      upiId: body.upiId,
      paymentMode: body.paymentMode,
      paymentDisplayName: body.paymentDisplayName,
      paymentInstructions: body.paymentInstructions,
      upiEnabled: body.upiEnabled,
      engineEnabled: body.engineEnabled !== undefined ? Boolean(body.engineEnabled) : undefined,
      maintenanceMode: maintenanceModeVal,
      maintenanceMessage: body.maintenanceMessage,
      minAppVersion: minVersionVal !== undefined ? parseInt(minVersionVal) : undefined,
      forceUpdate: body.forceUpdate,
      updateMessage: body.updateMessage,
    });

    return reply.send({ success: true, data: updated });
  }

  static async getAppVersions(_req: FastifyRequest, reply: FastifyReply) {
    try {
      const releases = await AdminService.getAppVersions();
      return reply.send({ success: true, data: releases });
    } catch (err: any) {
      return reply.status(500).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message || 'Unable to load APK release history' },
      });
    }
  }

  static async publishAppVersion(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const body = (req.body as any) || {};

    if (typeof body.versionCode !== 'number' || !Number.isSafeInteger(body.versionCode) ||
        typeof body.versionName !== 'string') {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'A numeric whole versionCode and versionName are required.' },
      });
    }

    try {
      const release = await AdminService.publishAppVersion({
        adminId: admin.sub,
        versionCode: body.versionCode,
        versionName: body.versionName,
        releaseNotes: typeof body.releaseNotes === 'string' ? body.releaseNotes : undefined,
        ipAddress: req.ip,
      });
      return reply.status(201).send({ success: true, data: release });
    } catch (err: any) {
      const statusCode = err.code === ErrorCodes.VALIDATION_ERROR ? 400 : 500;
      return reply.status(statusCode).send({
        success: false,
        error: { code: err.code || ErrorCodes.INTERNAL_ERROR, message: err.message || 'Unable to publish APK update notice' },
      });
    }
  }

  static async getFeatureFlags(_req: FastifyRequest, reply: FastifyReply) {
    const flags = await AdminService.getFeatureFlags();
    return reply.send({ success: true, data: flags });
  }

  static async toggleFeatureFlag(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { key } = req.params as { key: string };
    const body = req.body as any;

    const updated = await AdminService.toggleFeatureFlag(admin.sub, key, Boolean(body.isEnabled));
    return reply.send({ success: true, data: updated });
  }

  static async getAnnouncements(_req: FastifyRequest, reply: FastifyReply) {
    const announcements = await AdminService.getAnnouncements();
    return reply.send({ success: true, data: announcements });
  }

  static async createAnnouncement(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const body = req.body as any;

    const announcement = await AdminService.createAnnouncement({
      adminId: admin.sub,
      title: body.title,
      message: body.message,
      startDate: new Date(body.startDate),
      endDate: new Date(body.endDate),
      isEnabled: body.isEnabled !== false,
      actionText: body.actionText,
      actionUrl: body.actionUrl,
    });

    return reply.send({ success: true, data: announcement });
  }

  static async updateAnnouncement(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { id } = req.params as { id: string };
    const body = req.body as any;

    const updated = await AdminService.updateAnnouncement({
      adminId: admin.sub,
      id,
      title: body.title,
      message: body.message,
      startDate: body.startDate ? new Date(body.startDate) : undefined,
      endDate: body.endDate ? new Date(body.endDate) : undefined,
      isEnabled: body.isEnabled,
      actionText: body.actionText,
      actionUrl: body.actionUrl,
    });

    return reply.send({ success: true, data: updated });
  }

  static async deleteAnnouncement(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { id } = req.params as { id: string };
    await AdminService.deleteAnnouncement(admin.sub, id);
    return reply.send({ success: true, data: { message: 'Announcement deleted' } });
  }

  static async getAuditLogs(req: FastifyRequest, reply: FastifyReply) {
    const query = req.query as any;
    const logs = await AdminService.getAuditLogs({
      action: query.action,
      targetType: query.targetType,
      page: query.page ? parseInt(query.page) : 1,
      limit: query.limit ? parseInt(query.limit) : 50,
    });
    return reply.send({ success: true, data: logs });
  }
}
