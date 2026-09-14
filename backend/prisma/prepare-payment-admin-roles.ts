import crypto from 'crypto';
import { prisma } from '../src/db/prisma.js';
import { CryptoUtils } from '../src/utils/crypto.js';
import { AdminRole } from '../src/types/index.js';

const apply = process.argv.includes('--apply');

const assignments = [
  { envName: 'OWNER_ADMIN_EMAIL', role: AdminRole.SUPER_ADMIN, label: 'Owner/Admin' },
  { envName: 'CO_ADMIN_EMAIL', role: AdminRole.ADMIN, label: 'Co-Admin' },
] as const;

async function resolveExistingVerifiedUser(email: string) {
  const matches = await prisma.user.findMany({
    where: {
      email: { equals: email.trim(), mode: 'insensitive' },
      emailVerified: true,
    },
    select: { id: true, email: true, name: true, googleSub: true },
    take: 2,
  });
  if (matches.length !== 1) {
    throw new Error(`Expected exactly one existing verified Ride Boss user for ${email}; found ${matches.length}. No role was assigned.`);
  }
  return matches[0];
}

async function prepareRole(email: string, role: AdminRole, label: string) {
  const user = await resolveExistingVerifiedUser(email);
  const existing = await prisma.admin.findMany({
    where: {
      OR: [
        { linkedUserId: user.id },
        { email: { equals: user.email, mode: 'insensitive' } },
      ],
    },
    take: 2,
  });
  if (existing.length > 1) {
    throw new Error(`Multiple admin authorization records resolve to the same verified user. Refusing to assign ${label}.`);
  }

  console.log(`${apply ? 'Applying' : 'Dry run'}: ${label} -> existing verified user ${user.id}`);
  if (!apply) return;

  let admin;
  if (existing[0]) {
    if (existing[0].linkedUserId && existing[0].linkedUserId !== user.id) {
      throw new Error(`Existing admin authorization is linked to a different verified user. Refusing to relink ${label}.`);
    }
    admin = await prisma.admin.update({
      where: { id: existing[0].id },
      data: {
        email: user.email.toLowerCase(),
        name: user.name,
        role,
        linkedUserId: user.id,
        mustChangePassword: false,
      },
    });
  } else {
    // This is an authorization record linked 1:1 to the existing User row, not a duplicate User account.
    // The random password is never printed and is intentionally unusable; linked accounts use verified Google identity.
    const unusablePassword = crypto.randomBytes(48).toString('base64url');
    admin = await prisma.admin.create({
      data: {
        email: user.email.toLowerCase(),
        name: user.name,
        role,
        linkedUserId: user.id,
        passwordHash: await CryptoUtils.hashPassword(unusablePassword),
        mustChangePassword: false,
      },
    });
  }

  await prisma.adminAuditLog.create({
    data: {
      adminId: admin.id,
      action: 'PAYMENT_ADMIN_ROLE_LINKED',
      targetType: 'Admin',
      targetId: admin.id,
      newValue: JSON.stringify({ linkedUserId: user.id, role, label }),
      reason: 'Server-side role assignment linked to an existing verified Google-backed Ride Boss user',
    },
  });
}

async function main() {
  for (const assignment of assignments) {
    const email = process.env[assignment.envName]?.trim();
    if (!email) throw new Error(`${assignment.envName} must be set. No production role changes were made.`);
    await prepareRole(email, assignment.role, assignment.label);
  }
  if (!apply) console.log('Dry run complete. Re-run with --apply only after reviewing the resolved existing user IDs.');
}

main()
  .catch((error) => {
    console.error(`Role preparation failed: ${error instanceof Error ? error.message : 'Unknown error'}`);
    process.exitCode = 1;
  })
  .finally(async () => prisma.$disconnect());
