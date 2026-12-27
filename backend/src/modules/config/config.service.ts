import { prisma } from '../../db/prisma.js';
import { getRideBossReleaseInfo } from '../release/release-info.js';

const OFFICIAL_UPDATE_TELEGRAM_URL = 'https://t.me/RideBossOfficial';

export function resolveCustomerUpdateUrl(
  distributionUrl?: string,
  distributionChannel?: string,
  distributionStatus?: string,
): string {
  const isVerifiedOfficialPost =
    distributionChannel === 'telegram' &&
    distributionStatus === 'verified' &&
    /^https:\/\/t\.me\/RideBossOfficial\/[1-9][0-9]*$/.test(distributionUrl || '');
  return isVerifiedOfficialPost ? distributionUrl! : OFFICIAL_UPDATE_TELEGRAM_URL;
}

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

    // Only a version recorded after its official Telegram APK post is confirmed
    // is advertised to customers. Unpublished build candidates are never exposed.
    const publishedRelease = getRideBossReleaseInfo();
    const updateUrl = resolveCustomerUpdateUrl(
      publishedRelease.distributionUrl,
      publishedRelease.distributionChannel,
      publishedRelease.distributionStatus,
    );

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
      minAppVersion: configRecord.minAppVersion,
      forceUpdate: configRecord.forceUpdate,
      updateMessage: configRecord.updateMessage,
      updateUrl,
      versionPolicy: {
        latestVersionCode: publishedRelease.versionCode,
        minSupportedVersion: configRecord.minAppVersion,
        forceUpdate: configRecord.forceUpdate,
        updateMessage: configRecord.updateMessage,
        updateUrl,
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
