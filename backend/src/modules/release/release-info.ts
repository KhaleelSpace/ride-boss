import fs from 'node:fs';
import path from 'node:path';

export interface RideBossReleaseInfo {
  appName: 'Ride Boss';
  versionCode: number;
  versionName: string;
  releaseDate: string;
  fileName: string;
  sha256?: string;
  sourceSha?: string;
  publishedAtUtc?: string;
  sourceRunNumber?: number;
  apkSizeBytes?: number;
  buildStatus?: string;
  signingStatus?: string;
  distributionChannel?: string;
  distributionUrl?: string;
  distributionStatus?: string;
}

type Properties = Map<string, string>;

function parseProperties(raw: string): Properties {
  const values: Properties = new Map();
  for (const line of raw.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#') || !trimmed.includes('=')) continue;
    const [key, ...rest] = trimmed.split('=');
    const normalizedKey = key.trim();
    if (normalizedKey) values.set(normalizedKey, rest.join('=').trim());
  }
  return values;
}

function isValidDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const parsed = new Date(`${value}T00:00:00.000Z`);
  return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value;
}

function deriveVersionName(versionCode: number, releaseDate: string): string {
  // The November 15, 2026 production APK is a documented historical exception.
  if (versionCode === 261110001 && releaseDate === '2026-11-15') return '2026.11.15';
  const [year, month, day] = releaseDate.split('-');
  const sequence = String(versionCode).slice(-3);
  return `${year}.${month}.${day}.${sequence}`;
}

function isValidVersionCode(versionCode: number, releaseDate: string): boolean {
  if (versionCode === 261110001 && releaseDate === '2026-11-15') return true;
  const code = String(versionCode);
  const [year, month, day] = releaseDate.split('-');
  const prefix = `${year.slice(-2)}${month}${day}`;
  return /^\d{9}$/.test(code) && code.startsWith(prefix);
}

function firstValidRelease(
  candidates: Array<{ code?: string; name?: string; date?: string; sha?: string; sourceSha?: string; publishedAtUtc?: string; sourceRunNumber?: string; apkSizeBytes?: string; buildStatus?: string; signingStatus?: string; distributionChannel?: string; distributionUrl?: string; distributionStatus?: string; fileName?: string }>,
): RideBossReleaseInfo {
  for (const candidate of candidates) {
    const versionCode = Number(candidate.code || '');
    const releaseDate = candidate.date || '';
    if (!Number.isSafeInteger(versionCode) || versionCode <= 0 || !isValidDate(releaseDate)) continue;

    if (!isValidVersionCode(versionCode, releaseDate)) continue;
    const expectedVersionName = deriveVersionName(versionCode, releaseDate);
    const versionName = candidate.name || expectedVersionName;
    if (!/^\d{4}\.\d{2}\.\d{2}(?:\.\d{3})?$/.test(versionName)) continue;
    if (versionName !== expectedVersionName) continue;

    const result: RideBossReleaseInfo = {
      appName: 'Ride Boss',
      versionCode,
      versionName,
      releaseDate,
      fileName: candidate.fileName && /^[A-Za-z0-9._-]+\.apk$/.test(candidate.fileName)
        ? candidate.fileName
        : 'RideBoss.apk',
    };
    if (candidate.sha && /^[a-fA-F0-9]{64}$/.test(candidate.sha)) result.sha256 = candidate.sha.toLowerCase();
    if (candidate.sourceSha && /^[a-fA-F0-9]{40}$/.test(candidate.sourceSha)) result.sourceSha = candidate.sourceSha.toLowerCase();
    if (candidate.publishedAtUtc && !Number.isNaN(Date.parse(candidate.publishedAtUtc))) {
      result.publishedAtUtc = candidate.publishedAtUtc;
    }
    if (candidate.sourceRunNumber && /^[1-9][0-9]*$/.test(candidate.sourceRunNumber)) result.sourceRunNumber = Number(candidate.sourceRunNumber);
    if (candidate.apkSizeBytes && /^[1-9][0-9]*$/.test(candidate.apkSizeBytes)) result.apkSizeBytes = Number(candidate.apkSizeBytes);
    if (candidate.buildStatus === 'success') result.buildStatus = 'success';
    if (candidate.signingStatus === 'verified') result.signingStatus = 'verified';
    if (
      candidate.distributionChannel === 'telegram' &&
      candidate.distributionStatus === 'verified' &&
      /^https:\/\/t\.me\/RideBossOfficial\/[1-9][0-9]*$/.test(candidate.distributionUrl || '')
    ) {
      result.distributionChannel = 'telegram';
      result.distributionUrl = candidate.distributionUrl;
      result.distributionStatus = 'verified';
    }
    return result;
  }

  // Fail closed to the frozen production baseline rather than advertising an unpublished candidate.
  return {
    appName: 'Ride Boss',
    versionCode: 261110001,
    versionName: '2026.11.15',
    releaseDate: '2026-11-15',
    fileName: 'RideBoss.apk',
  };
}

export function parsePublishedReleaseInfo(publishedRaw: string, candidateRaw: string): RideBossReleaseInfo {
  const published = parseProperties(publishedRaw);
  const candidate = parseProperties(candidateRaw);

  return firstValidRelease([
    {
      code: published.get('VERSION_CODE'),
      name: published.get('VERSION_NAME'),
      date: published.get('RELEASE_DATE'),
      sha: published.get('APK_SHA256'),
      sourceSha: published.get('SOURCE_SHA'),
      publishedAtUtc: published.get('PUBLISHED_AT_UTC'),
      sourceRunNumber: published.get('SOURCE_RUN_NUMBER'),
      apkSizeBytes: published.get('APK_SIZE_BYTES'),
      buildStatus: published.get('BUILD_STATUS'),
      signingStatus: published.get('SIGNING_STATUS'),
      distributionChannel: published.get('DISTRIBUTION_CHANNEL'),
      distributionUrl: published.get('DISTRIBUTION_URL'),
      distributionStatus: published.get('DISTRIBUTION_STATUS'),
      fileName: published.get('FILE_NAME'),
    },
    {
      code: candidate.get('LAST_DISTRIBUTED_VERSION_CODE'),
      date: candidate.get('LAST_DISTRIBUTED_RELEASE_DATE'),
    },
  ]);
}

function readRepositoryFile(fileName: string): string {
  const candidates = [
    path.resolve(process.cwd(), fileName),
    path.resolve(process.cwd(), '..', fileName),
    path.resolve(process.cwd(), '..', '..', fileName),
  ];
  for (const candidate of candidates) {
    try {
      if (fs.existsSync(candidate)) return fs.readFileSync(candidate, 'utf8');
    } catch {
      // Continue to the next repository-root candidate.
    }
  }
  return '';
}

export function getRideBossReleaseInfo(): RideBossReleaseInfo {
  return parsePublishedReleaseInfo(
    readRepositoryFile('published-release.properties'),
    readRepositoryFile('release-version.properties'),
  );
}
