import crypto from 'crypto';
import { pathToFileURL } from 'url';
import { prisma } from '../src/db/prisma.js';
import { CryptoUtils } from '../src/utils/crypto.js';
import { AdminRole } from '../src/types/index.js';

export const OWNER_ADMIN_EMAIL = 'khaleelspace@gmail.com';
export const CANCELLED_CO_ADMIN_EMAIL = 'webkaleem@gmail.com';

const assignments = [
  { email: OWNER_ADMIN_EMAIL, role: AdminRole.SUPER_ADMIN, label: 'Owner/Admin' },
] as const;

type Logger = (message: string) => void;

async function resolveExistingVerifiedUser(client: any, email: string) {
  const matches = await client.user.findMany({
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
  if (!matches[0].googleSub?.trim()) {
    throw new Error(`Verified user ${email} is not linked to a Google identity. No role was assigned.`);
  }
  return matches[0];
}

async function resolveAdminRecord(client: any, user: any, label: string) {
  const existing = await client.admin.findMany({
    where: {
      OR: [
        { linkedUserId: user.id },
        { email: { equals: user.email, mode: 'insensitive' } },
      ],
    },
    take: 3,
  });
  if (existing.length > 1) {
    throw new Error(`Multiple admin authorization records resolve to the same verified user. Refusing to assign ${label}.`);
  }
  if (existing[0]?.linkedUserId && existing[0].linkedUserId !== user.id) {
    throw new Error(`Existing admin authorization is linked to a different verified user. Refusing to relink ${label}.`);
  }
  return existing[0] || null;
}

async function validateAssignments(client: any) {
  const resolved: Array<{ assignment: (typeof assignments)[number]; user: any; existing: any }> = [];
  for (const assignment of assignments) {
    const user = await resolveExistingVerifiedUser(client, assignment.email);
    const existing = await resolveAdminRecord(client, user, assignment.label);
    resolved.push({ assignment, user, existing });
  }
  return resolved;
}

export async function preparePaymentAdminRoles(options: {
  apply: boolean;
  configuredOwnerEmail?: string;
  staleCoAdminEmail?: string;
  logger?: Logger;
}) {
  const logger = options.logger || console.log;
  const configuredOwner = options.configuredOwnerEmail?.trim();
  if (configuredOwner && configuredOwner.toLowerCase() !== OWNER_ADMIN_EMAIL) {
    throw new Error(`OWNER_ADMIN_EMAIL must resolve to ${OWNER_ADMIN_EMAIL} for this rollout. No role was assigned.`);
  }

  if (options.staleCoAdminEmail?.trim()) {
    logger('Co-Admin provisioning is cancelled for this rollout; CO_ADMIN_EMAIL is ignored and will not be written.');
  }

  // Validate every requested rollout identity and all link conflicts before any write.
  const resolved = await validateAssignments(prisma);

  const cancelledCoAdminRecords = await prisma.admin.findMany({
    where: { email: { equals: CANCELLED_CO_ADMIN_EMAIL, mode: 'insensitive' } },
    select: { id: true, email: true, role: true, linkedUserId: true },
  });
  for (const record of cancelledCoAdminRecords) {
    logger(`Setup verification required: cancelled Co-Admin identity ${CANCELLED_CO_ADMIN_EMAIL} already has role ${record.role}. No role change was made.`);
  }

  for (const entry of resolved) {
    logger(`${options.apply ? 'Applying' : 'Dry run'}: ${entry.assignment.label} -> existing verified user ${entry.user.id}`);
  }

  if (!options.apply) {
    logger('Dry run complete. No admin roles or audit records were changed.');
    return { applied: false, assignments: resolved.length, cancelledCoAdminRecords };
  }

  await prisma.$transaction(async (tx) => {
    // Revalidate the complete requested set in the transaction before the first write.
    const transactionResolved = await validateAssignments(tx);

    for (const entry of transactionResolved) {
      const { assignment, user, existing } = entry;
      const previousValue = existing
        ? JSON.stringify({ email: existing.email, role: existing.role, linkedUserId: existing.linkedUserId })
        : null;

      let admin;
      if (existing) {
        admin = await tx.admin.update({
          where: { id: existing.id },
          data: {
            email: user.email.toLowerCase(),
            name: user.name,
            role: assignment.role,
            linkedUserId: user.id,
            mustChangePassword: false,
          },
        });
      } else {
        // Authorization record only; no User account is created or duplicated.
        const unusablePassword = crypto.randomBytes(48).toString('base64url');
        admin = await tx.admin.create({
          data: {
            email: user.email.toLowerCase(),
            name: user.name,
            role: assignment.role,
            linkedUserId: user.id,
            passwordHash: await CryptoUtils.hashPassword(unusablePassword),
            mustChangePassword: false,
          },
        });
      }

      await tx.adminAuditLog.create({
        data: {
          adminId: admin.id,
          action: 'PAYMENT_ADMIN_ROLE_LINKED',
          targetType: 'Admin',
          targetId: admin.id,
          previousValue,
          newValue: JSON.stringify({ linkedUserId: user.id, role: assignment.role, label: assignment.label }),
          reason: 'Server-side role assignment linked to an existing verified Google-backed Ride Boss user',
        },
      });
    }
  });

  return { applied: true, assignments: resolved.length, cancelledCoAdminRecords };
}

async function main() {
  await preparePaymentAdminRoles({
    apply: process.argv.includes('--apply'),
    configuredOwnerEmail: process.env.OWNER_ADMIN_EMAIL,
    staleCoAdminEmail: process.env.CO_ADMIN_EMAIL,
  });
}

const isDirectRun = process.argv[1]
  ? import.meta.url === pathToFileURL(process.argv[1]).href
  : false;

if (isDirectRun) {
  main()
    .catch((error) => {
      console.error(`Role preparation failed: ${error instanceof Error ? error.message : 'Unknown error'}`);
      process.exitCode = 1;
    })
    .finally(async () => prisma.$disconnect());
}
