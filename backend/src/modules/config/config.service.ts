import { prisma } from '../../db/prisma.js';

export class ConfigService {
  /**
   * Retrieves singleton AppConfig and combines with Feature Flags & Version rules
   */
  static async getAppConfig() {
    let configRecord = await prisma.appConfig.findUnique({
      where: { id: 'singleton_config' },
    });

    if (!configRecord) {
      configRecord = await prisma.appConfig.create({
        data: {
          id: 'singleton_config',
          telegramHandle: '@RideBossSupport',
          supportEmail: 'support@rideboss.app',
          merchantDisplayRef: 'BHARATPE2U0J0T1J8G45363@unitype',
          upiId: 'BHARATPE2U0J0T1J8G45363@unitype',
          paymentMode: 'UPI_MANUAL',
          paymentDisplayName: 'Ride Boss Membership',
          paymentInstructions: 'Pay using any UPI app (GPay, PhonePe, Paytm, BHIM) to BHARATPE2U0J0T1J8G45363@unitype and enter your UTR / Transaction ID for admin activation.',
          upiEnabled: true,
          maintenanceMode: false,
          minAppVersion: 1,
          forceUpdate: false,
        },
      });
    }

    // Telegram Update Bridge: report the latest explicitly current release only.
    // No schema change, version tracking, hosting or mandatory enforcement.
    const currentVersion = await prisma.appVersion.findFirst({
      where: { isCurrent: true },
      orderBy: { versionCode: 'desc' },
      select: { versionCode: true },
    });

    // Fetch feature flags
    const featureFlags = await prisma.featureFlag.findMany();
    const flagsMap: Record<string, boolean> = {};
    for (const flag of featureFlags) {
      flagsMap[flag.key] = flag.isEnabled;
    }

    return {
      telegramHandle: configRecord.telegramHandle,
      instagramHandle: configRecord.instagramHandle,
      supportEmail: configRecord.supportEmail,
      supportMessage: configRecord.supportMessage,
      merchantDisplayRef: configRecord.merchantDisplayRef || 'BHARATPE2U0J0T1J8G45363@unitype',
      upiId: (configRecord as any).upiId || configRecord.merchantDisplayRef || 'BHARATPE2U0J0T1J8G45363@unitype',
      paymentMode: (configRecord as any).paymentMode || 'UPI_MANUAL',
      paymentDisplayName: (configRecord as any).paymentDisplayName || 'Ride Boss Membership',
      paymentInstructions: (configRecord as any).paymentInstructions || 'Pay using any UPI app (GPay, PhonePe, Paytm, BHIM) to BHARATPE2U0J0T1J8G45363@unitype and enter your UTR / Transaction ID for admin activation.',
      upiEnabled: (configRecord as any).upiEnabled ?? true,
      engineEnabled: (configRecord as any).engineEnabled ?? true,
      maintenance: {
        isMaintenanceMode: configRecord.maintenanceMode,
        message: configRecord.maintenanceMessage,
      },
      versionPolicy: {
        // Backward compatibility is permanent: version data only advertises
        // an optional update. Never publish a minimum version or force-update
        // signal that older Android clients could interpret as an access block.
        latestVersionCode: currentVersion?.versionCode ?? 0,
        minSupportedVersion: 1,
        forceUpdate: false,
        updateMessage: 'An optional Ride Boss update is available. Your current app will continue to work.',
      },
      featureFlags: flagsMap,
    };
  }

  /**
   * Retrieves currently active announcements within date range
   */
  static async getActiveAnnouncements() {
    const now = new Date();
    const announcements = await prisma.announcement.findMany({
      where: {
        isEnabled: true,
        startDate: { lte: now },
        endDate: { gte: now },
      },
      orderBy: { createdAt: 'desc' },
    });

    return announcements.map((a) => ({
      id: a.id,
      title: a.title,
      message: a.message,
      actionText: a.actionText,
      actionUrl: a.actionUrl,
      startDate: a.startDate,
      endDate: a.endDate,
    }));
  }
}
