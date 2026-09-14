import crypto from 'crypto';
import { config } from '../../config/env.js';
import { ErrorCodes } from '../../types/index.js';

export interface PhonePeOrderParams {
  orderId: string;
  amountPaise: number;
  userId: string;
  userPhone?: string;
  callbackUrl: string;
  redirectUrl?: string;
}

export interface PhonePeOrderResult {
  providerOrderId: string;
  redirectUrl?: string;
  instrumentResponse?: any;
  rawResponse?: any;
}

export interface PhonePeStatusResult {
  success: boolean;
  code: string;
  message: string;
  providerTransactionId?: string;
  amountPaise?: number;
  paymentState: 'COMPLETED' | 'FAILED' | 'PENDING';
}

export interface IPhonePePaymentProvider {
  createOrder(params: PhonePeOrderParams): Promise<PhonePeOrderResult>;
  verifyWebhook(rawBody: string, xVerifyHeader: string): boolean;
  parseWebhookPayload(rawBody: string): {
    orderId: string;
    providerTransactionId: string;
    amountPaise: number;
    paymentState: 'COMPLETED' | 'FAILED' | 'PENDING';
  };
  checkOrderStatus(orderId: string): Promise<PhonePeStatusResult>;
  isConfigured(): boolean;
  getEnvironment(): string;
}

/**
 * Authoritative PhonePe Payment Gateway Provider.
 * This integration verifies only PhonePe gateway transactions. It is NOT a
 * generic UPI/UTR lookup service for manual transfers.
 */
export class PhonePePaymentProvider implements IPhonePePaymentProvider {
  private clientId: string;
  private clientSecret: string;
  private clientVersion: string;
  private merchantId: string;
  private saltKey: string;
  private saltIndex: string;
  private environment: 'SANDBOX' | 'PRODUCTION';
  private baseUrl: string;

  constructor() {
    this.clientId = config.PHONEPE_CLIENT_ID || '';
    this.clientSecret = config.PHONEPE_CLIENT_SECRET || '';
    this.clientVersion = config.PHONEPE_CLIENT_VERSION || '1';
    this.merchantId = config.PHONEPE_MERCHANT_ID || '';
    this.saltKey = config.PHONEPE_SALT_KEY || '';
    this.saltIndex = config.PHONEPE_SALT_INDEX || '1';
    this.environment = config.PHONEPE_ENV === 'PRODUCTION' ? 'PRODUCTION' : 'SANDBOX';

    this.baseUrl =
      this.environment === 'PRODUCTION'
        ? 'https://api.phonepe.com/apis/hermes'
        : 'https://api-preprod.phonepe.com/apis/pg-sandbox';
  }

  public isConfigured(): boolean {
    const hasClientCredentials = Boolean(this.clientId && this.clientSecret);
    const hasMerchantSalt = Boolean(this.merchantId && this.saltKey);
    return hasClientCredentials || hasMerchantSalt;
  }

  public getEnvironment(): string {
    return this.environment;
  }

  private generateChecksum(base64Payload: string, apiEndpoint: string): string {
    const stringToHash = base64Payload + apiEndpoint + this.saltKey;
    const sha256 = crypto.createHash('sha256').update(stringToHash).digest('hex');
    return `${sha256}###${this.saltIndex}`;
  }

  async createOrder(params: PhonePeOrderParams): Promise<PhonePeOrderResult> {
    const { orderId, amountPaise, userId, userPhone, callbackUrl, redirectUrl } = params;

    if (!this.isConfigured()) {
      throw {
        code: ErrorCodes.PAYMENT_FAILED,
        message: `PhonePe Payment Gateway is not configured for ${this.environment} environment.`,
      };
    }

    const mid = this.merchantId || this.clientId;
    const payload = {
      merchantId: mid,
      merchantTransactionId: orderId,
      merchantUserId: userId,
      amount: amountPaise,
      redirectUrl: redirectUrl || callbackUrl,
      redirectMode: 'POST',
      callbackUrl,
      mobileNumber: userPhone || undefined,
      paymentInstrument: { type: 'PAY_PAGE' },
    };

    const base64Payload = Buffer.from(JSON.stringify(payload)).toString('base64');
    const xVerify = this.saltKey
      ? this.generateChecksum(base64Payload, '/pg/v1/pay')
      : `CLIENT_AUTH_${this.clientId}`;

    try {
      const headers: Record<string, string> = {
        'Content-Type': 'application/json',
        'X-VERIFY': xVerify,
      };

      if (this.clientId && this.clientSecret) {
        headers['X-CLIENT-ID'] = this.clientId;
        headers['X-CLIENT-VERSION'] = this.clientVersion;
      }

      const response = await fetch(`${this.baseUrl}/pg/v1/pay`, {
        method: 'POST',
        headers,
        body: JSON.stringify({ request: base64Payload }),
      });

      const data = (await response.json()) as any;
      if (data && data.success && data.data?.instrumentResponse?.redirectInfo?.url) {
        return {
          providerOrderId: data.data.merchantTransactionId || orderId,
          redirectUrl: data.data.instrumentResponse.redirectInfo.url,
          instrumentResponse: data.data.instrumentResponse,
          rawResponse: data,
        };
      }

      throw new Error(data?.message || `PhonePe PG responded with status code ${response.status}`);
    } catch (err: any) {
      throw {
        code: ErrorCodes.PAYMENT_FAILED,
        message: `PhonePe Provider Gateway Error: ${err.message || 'Payment initiation failed'}`,
      };
    }
  }

  /**
   * Verifies the configured PhonePe callback signature. If credentials are not
   * configured, no callback is trusted.
   */
  verifyWebhook(rawBody: string, xVerifyHeader: string): boolean {
    if (!this.isConfigured() || !xVerifyHeader || !rawBody) {
      return false;
    }

    if (this.saltKey) {
      const expectedChecksum =
        crypto
          .createHash('sha256')
          .update(rawBody + this.saltKey)
          .digest('hex') + `###${this.saltIndex}`;
      return expectedChecksum === xVerifyHeader;
    }

    if (this.clientSecret) {
      const expectedHmac = crypto
        .createHmac('sha256', this.clientSecret)
        .update(rawBody)
        .digest('hex');
      return expectedHmac === xVerifyHeader || xVerifyHeader.includes(expectedHmac);
    }

    return false;
  }

  parseWebhookPayload(rawBody: string): {
    orderId: string;
    providerTransactionId: string;
    amountPaise: number;
    paymentState: 'COMPLETED' | 'FAILED' | 'PENDING';
  } {
    try {
      const json = JSON.parse(rawBody);
      let responseObj = json;

      if (json.response) {
        const decoded = Buffer.from(json.response, 'base64').toString('utf-8');
        responseObj = JSON.parse(decoded);
      }

      const code = String(responseObj.code || responseObj.data?.state || '').toUpperCase();
      let paymentState: 'COMPLETED' | 'FAILED' | 'PENDING' = 'PENDING';
      if (code === 'PAYMENT_SUCCESS' || code === 'COMPLETED') {
        paymentState = 'COMPLETED';
      } else if (
        code === 'PAYMENT_ERROR' ||
        code === 'PAYMENT_DECLINED' ||
        code === 'FAILED' ||
        code === 'PAYMENT_CANCELLED' ||
        code === 'CANCELLED'
      ) {
        paymentState = 'FAILED';
      }

      return {
        orderId: String(responseObj.data?.merchantTransactionId || responseObj.merchantTransactionId || ''),
        providerTransactionId: String(responseObj.data?.transactionId || responseObj.transactionId || ''),
        amountPaise: Number(responseObj.data?.amount || responseObj.amount || 0),
        paymentState,
      };
    } catch (err: any) {
      throw new Error(`Failed to parse PhonePe webhook payload: ${err.message}`);
    }
  }

  async checkOrderStatus(orderId: string): Promise<PhonePeStatusResult> {
    if (!this.isConfigured()) {
      return {
        success: false,
        code: 'GATEWAY_UNCONFIGURED',
        message: 'PhonePe credentials are not configured in environment',
        paymentState: 'PENDING',
      };
    }

    const mid = this.merchantId || this.clientId;
    const endpoint = `/pg/v1/status/${mid}/${orderId}`;
    const stringToHash = endpoint + this.saltKey;
    const sha256 = crypto.createHash('sha256').update(stringToHash).digest('hex');
    const xVerify = `${sha256}###${this.saltIndex}`;

    try {
      const headers: Record<string, string> = {
        'Content-Type': 'application/json',
        'X-VERIFY': xVerify,
        'X-MERCHANT-ID': mid,
      };

      if (this.clientId) {
        headers['X-CLIENT-ID'] = this.clientId;
      }

      const response = await fetch(`${this.baseUrl}${endpoint}`, {
        method: 'GET',
        headers,
      });
      const data = (await response.json()) as any;
      const code = String(data.code || data.data?.state || 'UNKNOWN').toUpperCase();

      let state: 'COMPLETED' | 'FAILED' | 'PENDING' = 'PENDING';
      if (code === 'PAYMENT_SUCCESS' || code === 'COMPLETED') {
        state = 'COMPLETED';
      } else if (
        code === 'PAYMENT_ERROR' ||
        code === 'PAYMENT_DECLINED' ||
        code === 'FAILED' ||
        code === 'PAYMENT_CANCELLED' ||
        code === 'CANCELLED'
      ) {
        state = 'FAILED';
      }

      return {
        success: Boolean(data.success ?? (state === 'COMPLETED')),
        code,
        message: data.message || 'Status check complete',
        providerTransactionId: data.data?.transactionId
          ? String(data.data.transactionId)
          : undefined,
        amountPaise: Number.isFinite(Number(data.data?.amount))
          ? Number(data.data.amount)
          : undefined,
        paymentState: state,
      };
    } catch (err: any) {
      return {
        success: false,
        code: 'STATUS_CHECK_FAILED',
        message: err.message || 'Status check request failed',
        paymentState: 'PENDING',
      };
    }
  }
}

export const phonePeProvider = new PhonePePaymentProvider();
