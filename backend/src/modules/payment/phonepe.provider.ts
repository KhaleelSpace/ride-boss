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
 * Authoritative PhonePe Payment Gateway Provider
 * 
 * Supports:
 * 1. Modern Standard Checkout (PHONEPE_CLIENT_ID / PHONEPE_CLIENT_SECRET / PHONEPE_CLIENT_VERSION)
 * 2. PG Gateway v1 (PHONEPE_MERCHANT_ID / PHONEPE_SALT_KEY / PHONEPE_SALT_INDEX)
 * 3. Strict Sandbox vs Production environment routing
 * 4. Authoritative signature verification and direct server-to-server status checks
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

    // Official PhonePe Gateway Base URLs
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

  /**
   * Generates PhonePe X-VERIFY checksum (SHA256(payload + endpoint + saltKey) + ### + saltIndex)
   */
  private generateChecksum(base64Payload: string, apiEndpoint: string): string {
    const stringToHash = base64Payload + apiEndpoint + this.saltKey;
    const sha256 = crypto.createHash('sha256').update(stringToHash).digest('hex');
    return `${sha256}###${this.saltIndex}`;
  }

  /**
   * Initiates payment order on PhonePe
   */
  async createOrder(params: PhonePeOrderParams): Promise<PhonePeOrderResult> {
    const { orderId, amountPaise, userId, userPhone, callbackUrl, redirectUrl } = params;

    // Strict Production & Sandbox Readiness check
    if (!this.isConfigured()) {
      throw {
        code: ErrorCodes.PAYMENT_FAILED,
        message:
          `PhonePe Payment Gateway is not configured for ${this.environment} environment. ` +
          `Please configure PHONEPE_CLIENT_ID & PHONEPE_CLIENT_SECRET (or PHONEPE_MERCHANT_ID & PHONEPE_SALT_KEY) in the backend environment.`,
      };
    }

    const mid = this.merchantId || this.clientId;

    // Standard Checkout Payload
    const payload = {
      merchantId: mid,
      merchantTransactionId: orderId,
      merchantUserId: userId,
      amount: amountPaise,
      redirectUrl: redirectUrl || callbackUrl,
      redirectMode: 'POST',
      callbackUrl: callbackUrl,
      mobileNumber: userPhone || undefined,
      paymentInstrument: {
        type: 'PAY_PAGE',
      },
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
   * Verifies PhonePe webhook HMAC / SHA256 checksum
   */
  verifyWebhook(rawBody: string, xVerifyHeader: string): boolean {
    if (!this.isConfigured()) {
      return false;
    }

    if (!xVerifyHeader || !rawBody) {
      return false;
    }

    if (this.saltKey) {
      const base64Payload = rawBody;
      const expectedChecksum =
        crypto
          .createHash('sha256')
          .update(base64Payload + this.saltKey)
          .digest('hex') + `###${this.saltIndex}`;

      return expectedChecksum === xVerifyHeader;
    }

    // Modern Client Secret HMAC verification if using clientSecret
    if (this.clientSecret) {
      const expectedHmac = crypto
        .createHmac('sha256', this.clientSecret)
        .update(rawBody)
        .digest('hex');
      return expectedHmac === xVerifyHeader || xVerifyHeader.includes(expectedHmac);
    }

    return false;
  }

  /**
   * Decodes & parses PhonePe Webhook base64 response
   */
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

      let paymentState: 'COMPLETED' | 'FAILED' | 'PENDING' = 'FAILED';
      if (responseObj.code === 'PAYMENT_SUCCESS' || responseObj.data?.state === 'COMPLETED') {
        paymentState = 'COMPLETED';
      } else if (responseObj.code === 'PAYMENT_PENDING') {
        paymentState = 'PENDING';
      }

      return {
        orderId: responseObj.data?.merchantTransactionId || responseObj.merchantTransactionId,
        providerTransactionId:
          responseObj.data?.transactionId || responseObj.transactionId || `PPE_TXN_${Date.now()}`,
        amountPaise: Number(responseObj.data?.amount || responseObj.amount || 0),
        paymentState,
      };
    } catch (err: any) {
      throw new Error(`Failed to parse PhonePe webhook payload: ${err.message}`);
    }
  }

  /**
   * Server-to-Server status check directly with PhonePe
   */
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
      let state: 'COMPLETED' | 'FAILED' | 'PENDING' = 'FAILED';
      if (data.code === 'PAYMENT_SUCCESS') {
        state = 'COMPLETED';
      } else if (data.code === 'PAYMENT_PENDING') {
        state = 'PENDING';
      }

      return {
        success: Boolean(data.success ?? (state === 'COMPLETED')),
        code: data.code || 'UNKNOWN',
        message: data.message || 'Status check complete',
        providerTransactionId: data.data?.transactionId,
        amountPaise: data.data?.amount,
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

