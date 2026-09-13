import { FastifyRequest, FastifyReply } from 'fastify';
import { PaymentService } from './payment.service.js';
import { ErrorCodes } from '../../types/index.js';
import { prisma } from '../../db/prisma.js';

export class PaymentController {
  static async createOrder(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const body = req.body as any;
    if (!body || !body.planId) return reply.status(400).send({ success:false,error:{code:ErrorCodes.VALIDATION_ERROR,message:'planId is required'} });
    try {
      const order = await PaymentService.createOrder({ userId:session.sub,deviceId:session.deviceId,planId:body.planId,userPhone:body.userPhone,redirectUrl:body.redirectUrl });
      return reply.send({ success:true,data:order });
    } catch (err:any) {
      return reply.status(err.code===ErrorCodes.INVALID_PLAN?400:500).send({success:false,error:{code:err.code||ErrorCodes.INTERNAL_ERROR,message:err.message||'Failed to create payment order'}});
    }
  }

  static async getPaymentStatus(req:FastifyRequest,reply:FastifyReply) {
    const session=(req as any).userSession; const {orderId}=req.params as {orderId:string};
    if(!orderId) return reply.status(400).send({success:false,error:{code:ErrorCodes.VALIDATION_ERROR,message:'orderId is required'}});
    try { return reply.send({success:true,data:await PaymentService.getPaymentStatus(orderId,session.sub)}); }
    catch(err:any){ return reply.status(err.code===ErrorCodes.NOT_FOUND?404:403).send({success:false,error:{code:err.code||ErrorCodes.INTERNAL_ERROR,message:err.message||'Failed to retrieve payment status'}}); }
  }

  static async getPaymentHistory(req:FastifyRequest,reply:FastifyReply) {
    const session=(req as any).userSession;
    const payments=await prisma.payment.findMany({where:{userId:session.sub},orderBy:{createdAt:'desc'},take:20});
    return reply.send({success:true,data:payments.map((p:any)=>({
      orderId:p.orderId,planId:p.planId,amountPaise:p.amountPaise,amountRupees:p.amountPaise/100,currency:p.currency,
      planName:p.planNameSnapshot,durationDays:p.durationDaysSnapshot,status:p.status,provider:p.provider,
      providerTransactionId:p.providerTransactionId,utr:p.utr,upiIdUsed:p.upiIdUsed,rejectionReason:p.rejectionReason,
      isMembershipApplied:p.isMembershipApplied,membershipAppliedAt:p.membershipAppliedAt,createdAt:p.createdAt,verifiedAt:p.verifiedAt
    }))});
  }

  static async submitUtr(req:FastifyRequest,reply:FastifyReply) {
    const session=(req as any).userSession; const {orderId}=req.params as {orderId:string}; const body=(req.body as any)||{};
    if(!orderId||!body.utr) return reply.status(400).send({success:false,error:{code:ErrorCodes.VALIDATION_ERROR,message:'orderId and utr are required'}});
    try { return reply.send({success:true,data:await PaymentService.submitUtr({userId:session.sub,orderId,utr:body.utr})}); }
    catch(err:any){ return reply.status(err.code===ErrorCodes.NOT_FOUND?404:400).send({success:false,error:{code:err.code||ErrorCodes.INTERNAL_ERROR,message:err.message||'Failed to submit payment UTR'}}); }
  }

  static async handleWebhook(req:FastifyRequest,reply:FastifyReply) {
    const rawBody=typeof req.body==='string'?req.body:JSON.stringify(req.body); const xVerifyHeader=(req.headers['x-verify'] as string)||'';
    try { return reply.send(await PaymentService.handlePhonePeWebhook(rawBody,xVerifyHeader)); }
    catch(err:any){ return reply.status(400).send({success:false,error:{code:err.code||ErrorCodes.INTERNAL_ERROR,message:err.message||'Webhook processing failed'}}); }
  }
}
