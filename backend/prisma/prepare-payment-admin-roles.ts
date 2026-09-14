import { pathToFileURL } from 'url';
import { prisma } from '../src/db/prisma.js';
import {
  OWNER_ADMIN_EMAIL,
  provisionOwnerAdminRole,
} from '../src/modules/admin/payment-admin-provisioning.service.js';

async function main() {
  const staleOwnerConfig = process.env.OWNER_ADMIN_EMAIL?.trim();
  if (
    staleOwnerConfig &&
    staleOwnerConfig.toLowerCase() !== OWNER_ADMIN_EMAIL
  ) {
    throw new Error(
      `OWNER_ADMIN_EMAIL must resolve to ${OWNER_ADMIN_EMAIL} for this rollout. No production role changes were made.`
    );
  }

  if (process.env.CO_ADMIN_EMAIL?.trim()) {
    console.warn(
      'CO_ADMIN_EMAIL is ignored: Co-Admin activation is cancelled for this rollout.'
    );
  }

  await provisionOwnerAdminRole({
    apply: process.argv.includes('--apply'),
  });
}

const isDirectRun =
  process.argv[1] &&
  import.meta.url === pathToFileURL(process.argv[1]).href;

if (isDirectRun) {
  main()
    .catch((error) => {
      console.error(
        `Role preparation failed: ${error instanceof Error ? error.message : 'Unknown error'}`
      );
      process.exitCode = 1;
    })
    .finally(async () => prisma.$disconnect());
}
