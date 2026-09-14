import test from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';
import {
  CANCELLED_CO_ADMIN_EMAIL,
  OWNER_ADMIN_EMAIL,
  provisionOwnerAdminRole,
} from '../modules/admin/payment-admin-provisioning.service.js';

async function clearProvisioningTestData() {
  await prisma.adminAuditLog.deleteMany();
  await prisma.admin.deleteMany();
  await prisma.session.deleteMany();
  await prisma.device.deleteMany();
  await prisma.membershipGrant.deleteMany();
  await prisma.paymentWebhookEvent.deleteMany();
  await prisma.payment.deleteMany();
  await prisma.membership.deleteMany();
  await prisma.user.deleteMany();
}

async function createVerifiedUser(email: string, suffix: string) {
  return prisma.user.create({
    data: {
      googleSub: `google-provision-${suffix}`,
      email,
      emailVerified: true,
      name: `Provision ${suffix}`,
      accountStatus: 'PENDING_PAYMENT',
    },
  });
}

test('owner-only payment admin provisioning is atomic and ignores stale Co-Admin config', async (t) => {
  await clearProvisioningTestData();
  try {
    await t.test('dry run performs no writes and cancelled Co-Admin is not provisioned', async () => {
      await clearProvisioningTestData();
      const owner = await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-dry');
      await createVerifiedUser(CANCELLED_CO_ADMIN_EMAIL, 'co-dry');

      const result = await provisionOwnerAdminRole({ apply: false });

      assert.equal(result.applied, false);
      assert.equal(result.owner.userId, owner.id);
      assert.equal(await prisma.admin.count(), 0);
      assert.equal(await prisma.adminAuditLog.count(), 0);
    });

    await t.test('apply provisions only Khaleel Owner/Admin with matching audit', async () => {
      await clearProvisioningTestData();
      const owner = await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-apply');
      await createVerifiedUser(CANCELLED_CO_ADMIN_EMAIL, 'co-apply');

      const result = await provisionOwnerAdminRole({ apply: true });

      assert.equal(result.applied, true);
      const admins = await prisma.admin.findMany();
      assert.equal(admins.length, 1);
      assert.equal(admins[0].email, OWNER_ADMIN_EMAIL);
      assert.equal(admins[0].linkedUserId, owner.id);
      assert.equal(admins[0].role, 'SUPER_ADMIN');
      assert.equal(
        await prisma.admin.count({
          where: { email: { equals: CANCELLED_CO_ADMIN_EMAIL, mode: 'insensitive' } },
        }),
        0
      );
      const auditLogs = await prisma.adminAuditLog.findMany();
      assert.equal(auditLogs.length, 1);
      assert.equal(auditLogs[0].adminId, admins[0].id);
      assert.equal(auditLogs[0].action, 'PAYMENT_ADMIN_ROLE_LINKED');
      assert.match(auditLogs[0].newValue || '', /SUPER_ADMIN/);
    });

    await t.test('existing cancelled Kaleem role is reported but not changed or revoked', async () => {
      await clearProvisioningTestData();
      await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-existing-co');
      const kaleem = await createVerifiedUser(CANCELLED_CO_ADMIN_EMAIL, 'co-existing');
      const existing = await prisma.admin.create({
        data: {
          email: CANCELLED_CO_ADMIN_EMAIL,
          name: 'Existing unrelated admin',
          passwordHash: 'unchanged-test-hash',
          role: 'ADMIN',
          linkedUserId: kaleem.id,
          mustChangePassword: false,
        },
      });

      const result = await provisionOwnerAdminRole({ apply: true });
      assert.equal(result.existingCancelledCoAdminRole?.adminId, existing.id);

      const after = await prisma.admin.findUniqueOrThrow({ where: { id: existing.id } });
      assert.equal(after.role, 'ADMIN');
      assert.equal(after.linkedUserId, kaleem.id);
      assert.equal(after.passwordHash, 'unchanged-test-hash');
      assert.equal(await prisma.adminAuditLog.count({ where: { adminId: existing.id } }), 0);
    });

    await t.test('missing owner identity fails before any role or audit write', async () => {
      await clearProvisioningTestData();
      await createVerifiedUser(CANCELLED_CO_ADMIN_EMAIL, 'co-no-owner');

      await assert.rejects(
        provisionOwnerAdminRole({ apply: true }),
        /Expected exactly one existing verified Ride Boss user/
      );
      assert.equal(await prisma.admin.count(), 0);
      assert.equal(await prisma.adminAuditLog.count(), 0);
    });

    await t.test('owner link conflict fails with no partial changes', async () => {
      await clearProvisioningTestData();
      await createVerifiedUser(OWNER_ADMIN_EMAIL, 'owner-conflict');
      const other = await createVerifiedUser('other-admin@example.com', 'other-conflict');
      await prisma.admin.create({
        data: {
          email: OWNER_ADMIN_EMAIL,
          name: 'Conflicting existing admin',
          passwordHash: 'unchanged',
          role: 'ADMIN',
          linkedUserId: other.id,
          mustChangePassword: false,
        },
      });

      const before = await prisma.admin.findFirstOrThrow({
        where: { email: OWNER_ADMIN_EMAIL },
      });
      await assert.rejects(
        provisionOwnerAdminRole({ apply: true }),
        /different verified user/
      );
      const after = await prisma.admin.findUniqueOrThrow({ where: { id: before.id } });
      assert.equal(after.role, before.role);
      assert.equal(after.linkedUserId, before.linkedUserId);
      assert.equal(after.passwordHash, before.passwordHash);
      assert.equal(await prisma.adminAuditLog.count(), 0);
    });
  } finally {
    await clearProvisioningTestData();
  }
});
