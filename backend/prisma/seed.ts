import { PrismaClient } from '@prisma/client';
import bcrypt from 'bcryptjs';
import { decideInitialAdminSeed } from '../src/utils/initial-admin-seed.js';

const prisma = new PrismaClient();

async function main() {
  console.log('--- Seeding Ride Boss Phase 2 Database ---');

  // 1. Seed Membership Plans (3 Days @ ₹79, 15 Days @ ₹199, 30 Days @ ₹349)
  const defaultPlans = [
    { name: '3 Days Access', pricePaise: 7900, durationDays: 3, displayOrder: 1, isEnabled: true },
    { name: '15 Days Access', pricePaise: 19900, durationDays: 15, displayOrder: 2, isEnabled: true },
    { name: '30 Days Access', pricePaise: 34900, durationDays: 30, displayOrder: 3, isEnabled: true },
  ];

  for (const plan of defaultPlans) {
    const existing = await prisma.plan.findFirst({ where: { name: plan.name } });
    if (!existing) {
      await prisma.plan.create({ data: plan });
      console.log(`✓ Created Plan: ${plan.name} (₹${plan.pricePaise / 100} / ${plan.durationDays} Days)`);
    } else {
      console.log(`ℹ Plan already exists: ${plan.name}`);
    }
  }

  // 2. Seed Singleton AppConfig
  const existingConfig = await prisma.appConfig.findUnique({ where: { id: 'singleton_config' } });
  if (!existingConfig) {
    await prisma.appConfig.create({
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
        maintenanceMessage: 'Ride Boss is temporarily under maintenance. Please try again later.',
        minAppVersion: 1,
        forceUpdate: false,
        updateMessage: 'A new version of Ride Boss is required to continue.',
      },
    });
    console.log('✓ Created Singleton AppConfig (Telegram: @RideBossSupport, UPI: BHARATPE2U0J0T1J8G45363@unitype)');
  } else {
    await prisma.appConfig.update({
      where: { id: 'singleton_config' },
      data: {
        merchantDisplayRef: 'BHARATPE2U0J0T1J8G45363@unitype',
        upiId: 'BHARATPE2U0J0T1J8G45363@unitype',
      },
    });
    console.log('✓ Updated Singleton AppConfig to UPI: BHARATPE2U0J0T1J8G45363@unitype');
  }

  // 3. Seed Feature Flags
  const defaultFlags = [
    { key: 'ride_filters', description: 'Enable distance and duration ride filters' },
    { key: 'fare_filter', description: 'Enable minimum fare filtering' },
    { key: 'goto_areas', description: 'Enable GO TO / Home preferred areas' },
    { key: 'nogo_areas', description: 'Enable NO GO / Danger alert areas' },
    { key: 'ride_history', description: 'Enable local ride log persistence' },
    { key: 'weekly_stats', description: 'Enable weekly ride summaries' },
    { key: 'rapido_support', description: 'Enable Rapido Captain driver integration' },
    { key: 'uber_support', description: 'Enable Uber Driver integration' },
    { key: 'ola_support', description: 'Enable Ola Driver integration' },
    { key: 'payments', description: 'Enable PhonePe membership payment checkout' },
    { key: 'telegram_support', description: 'Enable Telegram direct support button' },
  ];

  for (const flag of defaultFlags) {
    const existing = await prisma.featureFlag.findUnique({ where: { key: flag.key } });
    if (!existing) {
      await prisma.featureFlag.create({
        data: {
          key: flag.key,
          isEnabled: true,
          description: flag.description,
        },
      });
      console.log(`✓ Created Feature Flag: ${flag.key}`);
    }
  }

  // 4. Create the initial Super Admin only when no Admin identity exists.
  // Existing Admin emails, roles, permissions and password hashes are never rewritten.
  const adminEmail = (process.env.ADMIN_INITIAL_EMAIL || 'ridebossofficial@gmail.com').toLowerCase().trim();
  const existingAdmin = await prisma.admin.findUnique({ where: { email: adminEmail } });
  const existingSuperAdmin = existingAdmin
    ? null
    : await prisma.admin.findFirst({ where: { role: 'SUPER_ADMIN' } });
  const seedDecision = decideInitialAdminSeed(
    !!existingAdmin,
    !!existingSuperAdmin,
    process.env.ADMIN_INITIAL_PASSWORD
  );

  if (seedDecision.action === 'preserve-existing') {
    console.log(`ℹ Preserving existing Admin account and credentials: ${adminEmail}`);
  } else {
    const passwordHash = await bcrypt.hash(seedDecision.password, 12);
    const admin = await prisma.admin.create({
      data: {
        email: adminEmail,
        name: process.env.ADMIN_INITIAL_NAME || 'Ride Boss Admin',
        passwordHash,
        role: 'SUPER_ADMIN',
        mustChangePassword: true,
      },
    });

    await prisma.adminAuditLog.create({
      data: {
        adminId: admin.id,
        action: 'INITIAL_ADMIN_SEED',
        targetType: 'Admin',
        targetId: admin.id,
        reason: 'Initial system initialization from explicitly configured environment credentials',
      },
    });

    console.log(`✓ Created Initial Super Admin: ${adminEmail} (Role: SUPER_ADMIN)`);
  }

  console.log('--- Seed Completed Successfully ---');
}

main()
  .catch((e) => {
    console.error('Seed Error:', e);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
