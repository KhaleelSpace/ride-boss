import { FastifyRequest, FastifyReply } from 'fastify';
import { MembershipService } from './membership.service.js';

export class MembershipController {
  static async getMembership(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const membership = await MembershipService.getUserMembership(session.sub, session.deviceId);
    return reply.send({
      success: true,
      data: membership,
    });
  }
}
