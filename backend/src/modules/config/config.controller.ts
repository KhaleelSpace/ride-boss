import { FastifyRequest, FastifyReply } from 'fastify';
import { ConfigService } from './config.service.js';

export class ConfigController {
  static async getAppConfig(_req: FastifyRequest, reply: FastifyReply) {
    const configData = await ConfigService.getAppConfig();
    return reply.send({
      success: true,
      data: configData,
    });
  }

  static async getActiveAnnouncements(_req: FastifyRequest, reply: FastifyReply) {
    const announcements = await ConfigService.getActiveAnnouncements();
    return reply.send({
      success: true,
      data: announcements,
    });
  }
}
