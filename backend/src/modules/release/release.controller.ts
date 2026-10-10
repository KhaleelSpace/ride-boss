import { FastifyRequest, FastifyReply } from 'fastify';
import { ReleaseService } from './release.service.js';

export class ReleaseController {
  static async overview(_req: FastifyRequest, reply: FastifyReply) {
    return reply.send({ success: true, data: await ReleaseService.overview() });
  }
  static async prepare(req: FastifyRequest, reply: FastifyReply) {
    return ReleaseController.run(req, reply, () =>
      ReleaseService.prepare((req as any).adminSession.sub, req.body));
  }
  static async publish(req: FastifyRequest, reply: FastifyReply) {
    return ReleaseController.run(req, reply, () =>
      ReleaseService.publish((req as any).adminSession.sub, Number((req.body as any)?.versionCode)));
  }
  static async mandatory(req: FastifyRequest, reply: FastifyReply) {
    return ReleaseController.run(req, reply, () =>
      ReleaseService.makeMandatory((req as any).adminSession.sub, Number((req.body as any)?.versionCode)));
  }
  private static async run(_req: FastifyRequest, reply: FastifyReply, fn: () => Promise<any>) {
    try {
      return reply.send({ success: true, data: await fn() });
    } catch (err: any) {
      return reply.status(400).send({ success: false,
        error: { code: 'RELEASE_VALIDATION_FAILED', message: err?.message || 'Release operation failed' } });
    }
  }
}
