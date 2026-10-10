/** Device-level version telemetry. This is informational, never an authorization bypass. */
export type CustomerVersionStatus = 'LATEST' | 'UPDATE_NEEDED' | 'UNKNOWN_LEGACY' | 'UNRECOGNIZED';

export function validateDeviceVersionReport(body: unknown): { versionCode: number; versionName: string } {
  const input = body as Record<string, unknown> | null;
  const versionCode = input?.versionCode;
  const versionName = input?.versionName;
  if (typeof versionCode !== 'number' || !Number.isSafeInteger(versionCode) || (versionCode as number) < 1 || (versionCode as number) > 2100000000) {
    throw new Error('versionCode must be a positive Android version integer');
  }
  if (typeof versionName !== 'string' || versionName.length < 1 || versionName.length > 64 ||
      !/^[A-Za-z0-9][A-Za-z0-9._+\-]*$/.test(versionName)) {
    throw new Error('versionName must be a valid non-empty app version label');
  }
  return { versionCode: versionCode as number, versionName };
}

export function classifyCustomerVersion(
  installedCode: number | null | undefined,
  latestPublishedCode: number | null | undefined,
): CustomerVersionStatus {
  if (typeof installedCode !== 'number' || typeof latestPublishedCode !== 'number' || !Number.isSafeInteger(installedCode) || !Number.isSafeInteger(latestPublishedCode) ||
      (installedCode ?? 0) < 1 || (latestPublishedCode ?? 0) < 1) return 'UNKNOWN_LEGACY';
  if (installedCode === latestPublishedCode) return 'LATEST';
  return (installedCode as number) < (latestPublishedCode as number) ? 'UPDATE_NEEDED' : 'UNRECOGNIZED';
}
