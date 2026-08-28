import { FastifyRequest, FastifyReply } from 'fastify';
import { PlansService } from './plans.service.js';

export class PlansController {
  static async getPublicPlans(_req: FastifyRequest, reply: FastifyReply) {
    const plans = await PlansService.getPublicPlans();
    return reply.send({
      success: true,
      data: plans,
    });
  }
}
