import crypto from 'crypto';
import bcrypt from 'bcryptjs';
import { config } from '../config/env.js';
import { JwtAccessPayload, AdminJwtPayload } from '../types/index.js';

export class CryptoUtils {
  /**
   * Hashes a password securely using bcrypt with 12 salt rounds
   */
  static async hashPassword(password: string): Promise<string> {
    const salt = await bcrypt.genSalt(12);
    return bcrypt.hash(password, salt);
  }

  /**
   * Compares a plaintext password against a stored hash
   */
  static async verifyPassword(password: string, hash: string): Promise<boolean> {
    return bcrypt.compare(password, hash);
  }

  /**
   * Generates a cryptographically strong random token
   */
  static generateRandomToken(bytes = 32): string {
    return crypto.randomBytes(bytes).toString('hex');
  }

  /**
   * Generates a SHA-256 digest of a token (for safe refresh token storage)
   */
  static hashToken(token: string): string {
    return crypto.createHash('sha256').update(token).digest('hex');
  }

  /**
   * Alias for hashing refresh tokens
   */
  static hashRefreshToken(token: string): string {
    return this.hashToken(token);
  }

  /**
   * Anonymizes/hashes IP address for privacy-safe storage
   */
  static hashIpAddress(ip: string | undefined): string | null {
    if (!ip) return null;
    return crypto.createHash('sha256').update(ip + config.JWT_ACCESS_SECRET).digest('hex').substring(0, 16);
  }

  /**
   * Generates unique Ride Boss Order ID format (e.g. RB_ORD_1724749200_a1b2c3d4)
   */
  static generateOrderId(): string {
    const timestamp = Math.floor(Date.now() / 1000);
    const randomHex = crypto.randomBytes(4).toString('hex');
    return `RB_ORD_${timestamp}_${randomHex}`;
  }
}
