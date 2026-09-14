import crypto from 'crypto';
import { prisma } from '../../db/prisma.js';
import { CryptoUtils } from '../../utils/crypto.js';
import { AdminRole } from '../../types/index.js';

export const OWNER_ADMIN_EMAIL = 'khaleelspace@gmail.com';
export const CANCELLED_CO_ADMIN_EMAIL = 'webkaleem@gmail.com';

type RolePlan = Awaited<ReturnType<typeof prevalidateOwnerAdminRole>>;

type ProvisionResult = {
  applied: boolean;
  owner: { userId: string; email: string; role: AdminRole };
  existingCancelledCoAdminRole: {
    adminId: string;
    linkedUserId: string | null;
    role: string;
  } | null;
};

async function resolveExactlyOneVerifiedUser(tx: any, email: string) {
  const matches = await tx.user.findMany({
    where: {
      email: { equals: email.trim(), mode: 'insensitive' },
      emailVerified: true,
    },
    select: { id: true, email: true, name: true, googleSub: true },
    take: 2,
  });
  if (matches.length !== 1) {
    throw new Error(
      `Expected exactly one existing verified Ride Boss user for ${email}; found ${matches.length}. No role was assigned.`
    );
  }
  return matches[0];
}

async function resolveCompatibleAdmin(tx: any, user: any) {
  const byUser = await tx.admin.findMany({
    where: { linkedUserId: user.id },
    take: 2,
  });
  if (byUser.length > 1) {
    throw new Error('Multiple admin authorization records are linked to the Owner/Admin user. No role was assigned.');
  }

  const byEmail = await tx.admin.findMany({
    where: { email: { equals: user.email, mode: 'insensitive' } },
    take: 2,
  });
  if (byEmail.length > 1) {
    throw new Error('Multiple admin authorization records use the Owner/Admin email. No role was assigned.');
  }

  if (byUser[0] && byEmail[0] && byUser[0].id !== byEmail[0].id) {
    throw new Error(
      'Owner/Admin identity resolves to conflicting admin authorization records. Refusing to change roles.'
    );
  }

  const existing = byUser[0] || byEmail[0] || null;
  if (existing?.linkedUserId && existing.linkedUserId !== user.id) {
    throw new Error(
      'Existing Owner/Admin authorization is linked to a different verified user. Refusing to relink.'
    );
  }
  return existing;
}

async function inspectCancelledCoAdmin(tx: any) {
  const existing = await tx.admin.findFirst({
    where: { email: { equals: CANCELLED_CO_ADMIN_EMAIL, mode: 'insensitive' } },
    select: { id: true, linkedUserId: true, role: true },
  });
  return existing
    ? { adminId: existing.id, linkedUserId: existing.linkedUserId, role: existing.role }
    : null;
}

export async function prevalidateOwnerAdminRole(client: any = prisma) {
  const ownerUser = await resolveExactlyOneVerifiedUser(client, OWNER_ADMIN_EMAIL);
  const existingOwnerAdmin = await resolveCompatibleAdmin(client, ownerUser);

  const cancelledCoAdminUser = await client.user.findMany({
    where: { email: { equals: CANCELLED_CO_ADMIN_EMAIL, mode: 'insensitive' } },
    select: { id: true, emailVerified: true },
    take: 2,
  });
  if (cancelledCoAdminUser.length > 1) {
    throw new Error(
      'Cancelled Co-Admin identity resolves to multiple users. Report this setup issue separately before provisioning.'
    );
  }

  const existingCancelledCoAdminRole = await inspectCancelledCoAdmin(client);
  return { ownerUser, existingOwnerAdmin, existingCancelledCoAdminRole };
}

async function applyOwnerPlan(
  tx: any,
  plan: RolePlan
): Promise<{ userId: string; email: string; role: AdminRole }> {
  // Re-resolve inside the write transaction so validation and mutation are not separated by a race.
  const ownerUser = await resolveExactlyOneVerifiedUser(tx, OWNER_ADMIN_EMAIL);
  if (
    ownerUser.id !== plan.ownerUser.id ||
    ownerUser.googleSub !== plan.ownerUser.googleSub ||
    ownerUser.email.toLowerCase() !== plan.ownerUser.email.toLowerCase()
  ) {
    throw new Error('Owner/Admin verified identity changed after prevalidation. No role was assigned.');
  }

  const existingOwnerAdmin = await resolveCompatibleAdmin(tx, ownerUser);
  if ((existingOwnerAdmin?.id || null) !== (plan.existingOwnerAdmin?.id || null)) {
    throw new Error('Owner/Admin authorization changed after prevalidation. No role was assigned.');
  }

  const previousValue = existingOwnerAdmin
    ? JSON.stringify({
        email: existingOwnerAdmin.email,
        name: existingOwnerAdmin.name,
        role: existingOwnerAdmin.role,
        linkedUserId: existingOwnerAdmin.linkedUserId,
      })
    : null;

  let admin;
  if (existingOwnerAdmin) {
    admin = await tx.admin.update({
      where: { id: existingOwnerAdmin.id },
      data: {
        email: ownerUser.email.toLowerCase(),
        name: ownerUser.name,
        role: AdminRole.SUPER_ADMIN,
        linkedUserId: ownerUser.id,
        mustChangePassword: false,
      },
    });
  } else {
    const unusablePassword = crypto.randomBytes(48).toString('base64url');
    admin = await tx.admin.create({
      data: {
        email: ownerUser.email.toLowerCase(),
        name: ownerUser.name,
        role: AdminRole.SUPER_ADMIN,
        linkedUserId: ownerUser.id,
        passwordHash: await CryptoUtils.hashPassword(unusablePassword),
        mustChangePassword: false,
      },
    });
  }

  const newValue = JSON.stringify({
    linkedUserId: ownerUser.id,
    role: AdminRole.SUPER_ADMIN,
    label: 'Owner/Admin',
  });
  await tx.adminAuditLog.create({
    data: {
      adminId: admin.id,
      action: 'PAYMENT_ADMIN_ROLE_LINKED',
      targetType: 'Admin',
      targetId: admin.id,
      previousValue,
      newValue,
      reason: 'Owner-only rollout linked to the existing verified Google-backed Ride Boss user',
    },
  });

  return {
    userId: ownerUser.id,
    email: ownerUser.email.toLowerCase(),
    role: AdminRole.SUPER_ADMIN,
  };
}

export async function provisionOwnerAdminRole(options: {
  apply: boolean;
  client?: any;
}): Promise<ProvisionResult> {
  const client = options.client || prisma;
  const plan = await prevalidateOwnerAdminRole(client);

  if (plan.existingCancelledCoAdminRole) {
    console.warn(
      `SETUP ISSUE ONLY: ${CANCELLED_CO_ADMIN_EMAIL} already has admin role ${plan.existingCancelledCoAdminRole.role}. ` +
        'Co-Admin activation is cancelled; this rollout will not modify or revoke that role.'
    );
  } else {
    console.log(
      `Verified: cancelled Co-Admin ${CANCELLED_CO_ADMIN_EMAIL} will not be provisioned.`
    );
  }

  console.log(
    `${options.apply ? 'Applying' : 'Dry run'}: Owner/Admin -> existing verified user ${plan.ownerUser.id}`
  );

  if (!options.apply) {
    console.log('Dry run complete. No role or audit changes were written.');
    return {
      applied: false,
      owner: {
        userId: plan.ownerUser.id,
        email: plan.ownerUser.email.toLowerCase(),
        role: AdminRole.SUPER_ADMIN,
      },
      existingCancelledCoAdminRole: plan.existingCancelledCoAdminRole,
    };
  }

  const owner = await client.$transaction(async (tx: any) => {
    const result = await applyOwnerPlan(tx, plan);
    // The cancelled Co-Admin is intentionally never provisioned, updated or revoked here.
    const coAdminAtWriteTime = await inspectCancelledCoAdmin(tx);
    if (
      JSON.stringify(coAdminAtWriteTime) !==
      JSON.stringify(plan.existingCancelledCoAdminRole)
    ) {
      throw new Error(
        'Cancelled Co-Admin setup changed after prevalidation. No Owner/Admin role change was committed.'
      );
    }
    return result;
  });

  return {
    applied: true,
    owner,
    existingCancelledCoAdminRole: plan.existingCancelledCoAdminRole,
  };
}
