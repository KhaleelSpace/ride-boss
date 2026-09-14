import test from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';
import {
  CANCELLED_CO_ADMIN_EMAIL,
  OWNER_ADMIN_EMAIL,
  preparePaymentAdminRoles,
} from '../../prisma/prepare-payment-admin-roles.js';

const OTHER_USER_EMAIL = 'role-conflict@example.com';

async function clearProvisioningTestData() {
  await prisma.adminAuditLog.deleteMany();
  await prisma.admin.deleteMany();
  await prisma.session.deleteMany();
  await prisma.device.deleteMany();
  await prisma.membershipGrant.deleteMany();
  await prisma.paymentWebhookEvent.deleteMany();
  await prisma.payment.deleteMany();
  await prisma.membership.deleteMany();
  await prisma.user.deleteMany({
    where: {
      email: { in: [OWNER_ADMIN_EMAIL, CANCELLED_CO_ADMIN_EMAIL, OTHER_USER_EMAIL] },
    },
  });
}

async function createVerifiedUser(email: string, suffix: string) {
  return prisma.user.create({
    data: {
      googleSub: `google-${suffix}`,
      email,
      emailVerified: true,
      name: `Role Test ${suffix}`,
      accountStatus: 'PENDING_PAYMENT',
    },
  });
}

const quiet = () => undefined;

test('owner-only payment admin provisioning', async (t) => {
  try {
    await t.test('stale Co-Admin configuration cannot provision Kaleem', async () => {
      await clearProvisioningTestData();
      const ownerUser = await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner');
      await createVerifiedUser(CANCELLED_CO_ADMIN_EMAIL, 'kaleem');

      await preparePaymentAdminRoles({
        apply: true,
        configuredOwnerEmail: OWNER_ADMIN_EMAIL,
        staleCoAdminEmail: CANCELLED_CO_ADMIN_EMAIL,
        logger: quiet,
      });

      const ownerAdmin = await prisma.admin.findUnique({ where: { email: OWNER_ADMIN_EMAIL } });
      const kaleemAdmin = await prisma.admin.findUnique({ where: { email: CANCELLED_CO_ADMIN_EMAIL } });
      assert.ok(ownerAdmin);
      assert.equal(ownerAdmin.role, 'SUPER_ADMIN');
      assert.equal(ownerAdmin.linkedUserId, ownerUser.id);
      assert.equal(kaleemAdmin, null);
      assert.equal(await prisma.adminAuditLog.count({ where: { adminId: ownerAdmin.id } }), 1);
    });

    await t.test('dry run validates owner identity without any writes', async () => {
      await clearProvisioningTestData();
      await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-dry');

      const result = await preparePaymentAdminRoles({
        apply: false,
        configuredOwnerEmail: OWNER_ADMIN_EMAIL,
        staleCoAdminEmail: CANCELLED_CO_ADMIN_EMAIL,
        logger: quiet,
      });

      assert.equal(result.applied, false);
      assert.equal(await prisma.admin.count(), 0);
      assert.equal(await prisma.adminAuditLog.count(), 0);
    });

    await t.test('identity-link conflict fails before writes and leaves no partial owner change', async () => {
      await clearProvisioningTestData();
      await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-conflict');
      const otherUser = await createVerifiedUser(OTHER_USER_EMAIL, 'other');
      const conflictingAdmin = await prisma.admin.create({
        data: {
          email: OWNER_ADMIN_EMAIL,
          passwordHash: 'existing-test-hash',
          name: 'Conflicting Admin',
          role: 'ADMIN',
          mustChangePassword: false,
          linkedUserId: otherUser.id,
        },
      });

      await assert.rejects(
        () => preparePaymentAdminRoles({
          apply: true,
          configuredOwnerEmail: OWNER_ADMIN_EMAIL,
          logger: quiet,
        }),
        /different verified user/i
      );

      const unchanged = await prisma.admin.findUniqueOrThrow({ where: { id: conflictingAdmin.id } });
      assert.equal(unchanged.role, 'ADMIN');
      assert.equal(unchanged.linkedUserId, otherUser.id);
      assert.equal(await prisma.admin.count(), 1);
      assert.equal(await prisma.adminAuditLog.count(), 0);
    });

    await t.test('mismatched owner configuration is rejected without writes', async () => {
      await clearProvisioningTestData();
      await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-config');

      await assert.rejects(
        () => preparePaymentAdminRoles({
          apply: true,
          configuredOwnerEmail: 'different-owner@example.com',
          logger: quiet,
        }),
        /must resolve to khaleelspace@gmail.com/i
      );

      assert.equal(await prisma.admin.count(), 0);
      assert.equal(await prisma.adminAuditLog.count(), 0);
    });

    await t.test('an existing Kaleem role is reported but never changed by owner rollout', async () => {
      await clearProvisioningTestData();
      await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-existing-kaleem');
      const kaleemUser = await createVerifiedUser(CANCELLED_CO_ADMIN_EMAIL, 'kaleem-existing');
      const existingKaleemAdmin = await prisma.admin.create({
        data: {
          email: CANCELLED_CO_ADMIN_EMAIL,
          passwordHash: 'existing-kaleem-test-hash',
          name: kaleemUser.name,
          role: 'ADMIN',
          mustChangePassword: false,
          linkedUserId: kaleemUser.id,
        },
      });

      const result = await preparePaymentAdminRoles({
        apply: true,
        configuredOwnerEmail: OWNER_ADMIN_EMAIL,
        staleCoAdminEmail: CANCELLED_CO_ADMIN_EMAIL,
        logger: quiet,
      });

      assert.equal(result.cancelledCoAdminRecords.length, 1);
      const unchanged = await prisma.admin.findUniqueOrThrow({ where: { id: existingKaleemAdmin.id } });
      assert.equal(unchanged.role, 'ADMIN');
      assert.equal(unchanged.linkedUserId, kaleemUser.id);
      assert.equal(unchanged.email, CANCELLED_CO_ADMIN_EMAIL);
    });
  } finally {
    await clearProvisioningTestData();
    await prisma.$disconnect();
  }
});
