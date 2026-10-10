import { createHash, createHmac, timingSafeEqual } from 'node:crypto';
import { prisma } from '../../db/prisma.js';
import { AdminService } from '../admin/admin.service.js';

/** Immutable hosted artifact verification, separate from time-critical driver code. */
export class ReleaseService {
  static expectedHost() { return (process.env.APK_ARTIFACT_ALLOWED_HOST || '').toLowerCase(); }
  static expectedSigner() { return (process.env.APK_RELEASE_SIGNING_SHA256 || '').toLowerCase().replace(/:/g, ''); }

  static async verifyArtifact(url: string, expectedSha: string, expectedBytes: number) {
    const parsed = new URL(url);
    if (parsed.protocol !== 'https:' || !this.expectedHost() || parsed.hostname.toLowerCase() !== this.expectedHost() ||
      parsed.username || parsed.password || parsed.port || parsed.searchParams.has('token')) {
      throw new Error('APK host is not approved or release storage is not configured');
    }
    if (!/^[a-f0-9]{64}$/.test(expectedSha) || !Number.isSafeInteger(expectedBytes) ||
      expectedBytes < 1024 || expectedBytes > 120 * 1024 * 1024) {
      throw new Error('Invalid APK digest or file size');
    }
    const response = await fetch(url, {
      redirect: 'manual',
      signal: AbortSignal.timeout(90_000),
    });
    if (!response.ok || !response.body) throw new Error('Approved APK is not reachable');
    if (response.headers.get('content-length') &&
      Number(response.headers.get('content-length')) !== expectedBytes) {
      await response.body.cancel();
      throw new Error('Hosted APK size mismatch');
    }
    const digest = createHash('sha256');
    let bytes = 0;
    for await (const chunk of response.body as any) {
      bytes += chunk.byteLength;
      if (bytes > expectedBytes) throw new Error('Hosted APK exceeds approved size');
      digest.update(chunk);
    }
    if (bytes !== expectedBytes || digest.digest('hex') !== expectedSha) {
      throw new Error('Hosted APK SHA-256 mismatch');
    }
    return true;
  }

  static async overview() {
    const [latest, prepared, cfg] = await Promise.all([
      prisma.appVersion.findFirst({ where: { isCurrent: true, publishedAt: { not: null } }, orderBy: { versionCode: 'desc' } }),
      prisma.appVersion.findFirst({ where: { publishedAt: null, verifiedAt: { not: null } }, orderBy: { versionCode: 'desc' } }),
      prisma.appConfig.findUnique({ where: { id: 'singleton_config' } }),
    ]);
    return {
      latestVersionCode: latest?.versionCode ?? null,
      latestVersionName: latest?.versionName ?? null,
      publishedAt: latest?.publishedAt ?? null,
      minimumSupportedVersionCode: cfg?.minAppVersion ?? 1,
      isMandatory: !!latest && (cfg?.minAppVersion ?? 1) >= latest.versionCode,
      preparedVersionCode: prepared?.versionCode ?? null,
      downloadUrl: '/download',
      releaseUrl: '/release',
    };
  }

  static async getPublicRelease() {
    return prisma.appVersion.findFirst({
      where: { isCurrent: true, publishedAt: { not: null }, artifactUrl: { not: null } },
      orderBy: { versionCode: 'desc' },
    });
  }

  /** Prepares metadata from an independently signed-and-verified release manifest.
   * Certificate identity must match separately pinned deployment config.
   * This endpoint cannot itself prove the APK certificate; release CI uses apksigner.
   */
  static async prepare(adminId: string, raw: any) {
    const versionCode = Number(raw?.versionCode);
    const versionName = raw?.versionName;
    const url = raw?.artifactUrl;
    const apkSha256 = raw?.apkSha256?.toLowerCase();
    const signingSha256 = raw?.signingSha256?.toLowerCase().replace(/:/g, '');
    const apkBytes = Number(raw?.apkBytes);
    // HMAC attestation must be emitted by trusted offline APK verifier after
    // apksigner checks package, version, and original Release signing certificate.
    const proofKey = process.env.APK_RELEASE_MANIFEST_KEY || '';
    const givenProof = String(raw?.verificationProof || '').toLowerCase();
    const proofPayload = [versionCode, versionName, apkSha256, apkBytes, signingSha256].join(':');
    const expectedProof = proofKey.length >= 32
      ? createHmac('sha256', proofKey).update(proofPayload).digest('hex') : '';
    const proofValid = /^[a-f0-9]{64}$/.test(givenProof) && !!expectedProof &&
      timingSafeEqual(Buffer.from(givenProof, 'hex'), Buffer.from(expectedProof, 'hex'));
    if (!proofValid) throw new Error('Trusted signed APK verification proof is missing or invalid');
    if (!Number.isSafeInteger(versionCode) || versionCode <= 1 ||
      typeof versionName !== 'string' || !/^\d+\.\d+$/.test(versionName) ||
      typeof url !== 'string' || !/^https:\/\//.test(url) ||
      !this.expectedSigner() || signingSha256 !== this.expectedSigner()) {
      throw new Error('Approved release manifest / signing identity is invalid or unconfigured');
    }
    await this.verifyArtifact(url, apkSha256, apkBytes);
    return prisma.$transaction(async tx => {
      await tx.$executeRaw`SELECT pg_advisory_xact_lock(9241714)`;
      const max = await tx.appVersion.findFirst({ orderBy: { versionCode: 'desc' } });
      if (max && versionCode <= max.versionCode) throw new Error('Reused or downgraded release versionCode');
      const candidate = await tx.appVersion.create({
        data: {
          versionCode, versionName, isCurrent: false, isSupported: true,
          artifactUrl: url, apkSha256, signingSha256, apkBytes,
          verifiedAt: new Date(),
        },
      });
      await AdminService.writeAuditLog({
        adminId, action: 'RELEASE_PREPARED', targetType: 'AppVersion', targetId: candidate.id,
        newValue: { versionCode, versionName, apkSha256 },
      }, tx);
      return { preparedVersionCode: versionCode };
    });
  }

  static async publish(adminId: string, versionCode: number) {
    const candidate = await prisma.appVersion.findUnique({ where: { versionCode } });
    if (!candidate || candidate.publishedAt || !candidate.verifiedAt || !candidate.artifactUrl ||
      !candidate.apkSha256 || !candidate.apkBytes ||
      candidate.signingSha256 !== this.expectedSigner() || !this.expectedSigner()) {
      throw new Error('Version is not an approved prepared release');
    }
    await this.verifyArtifact(candidate.artifactUrl, candidate.apkSha256, candidate.apkBytes);
    return prisma.$transaction(async tx => {
      await tx.$executeRaw`SELECT pg_advisory_xact_lock(9241714)`;
      const current = await tx.appVersion.findFirst({ where: { isCurrent: true } });
      if (current && current.versionCode >= versionCode) throw new Error('Latest release cannot be downgraded');
      const cfg = await tx.appConfig.findUnique({ where: { id: 'singleton_config' } });
      if (cfg && cfg.minAppVersion > versionCode) throw new Error('Release below mandatory version');
      await tx.appVersion.updateMany({ where: { isCurrent: true }, data: { isCurrent: false } });
      const published = await tx.appVersion.update({
        where: { versionCode }, data: { isCurrent: true, publishedAt: new Date(), releaseDate: new Date() },
      });
      await AdminService.writeAuditLog({
        adminId, action: 'RELEASE_PUBLISHED', targetType: 'AppVersion', targetId: published.id,
        previousValue: current && { versionCode: current.versionCode },
        newValue: { versionCode, versionName: published.versionName },
      }, tx);
      // IMPORTANT: no minimum supported version change here.
      return { latestVersionCode: versionCode, mandatoryUnchanged: cfg?.minAppVersion ?? 1 };
    });
  }

  static async makeMandatory(adminId: string, versionCode: number) {
    const current = await this.getPublicRelease();
    if (!current || current.versionCode !== versionCode || !current.artifactUrl ||
        !current.apkSha256 || !current.apkBytes || current.signingSha256 !== this.expectedSigner() ||
        !this.expectedSigner()) {
      throw new Error('Only the latest verified published APK may be made mandatory');
    }
    await this.verifyArtifact(current.artifactUrl, current.apkSha256, current.apkBytes);
    return prisma.$transaction(async tx => {
      await tx.$executeRaw`SELECT pg_advisory_xact_lock(9241714)`;
      const active = await tx.appVersion.findFirst({ where: { isCurrent: true, publishedAt: { not: null } } });
      if (!active || active.versionCode !== versionCode) throw new Error('Published release changed; retry');
      const cfg = await tx.appConfig.findUnique({ where: { id: 'singleton_config' } });
      if ((cfg?.minAppVersion ?? 1) > versionCode) throw new Error('Cannot lower the minimum version');
      await tx.appConfig.upsert({
        where: { id: 'singleton_config' },
        create: { id: 'singleton_config', minAppVersion: versionCode, forceUpdate: false },
        update: { minAppVersion: versionCode, forceUpdate: false },
      });
      await AdminService.writeAuditLog({
        adminId, action: 'LATEST_VERSION_MANDATORY', targetType: 'AppConfig', targetId: 'singleton_config',
        previousValue: { minimumSupportedVersionCode: cfg?.minAppVersion ?? 1 },
        newValue: { minimumSupportedVersionCode: versionCode },
      }, tx);
      return { minimumSupportedVersionCode: versionCode };
    });
  }
}
