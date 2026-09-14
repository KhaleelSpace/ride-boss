import { prisma } from '../src/db/prisma.js';
import { manualPaymentIdentity, phonePePaymentIdentity } from '../src/modules/payment/payment-verification.policy.js';

const apply = process.argv.includes('--apply');

async function main() {
  const payments = await prisma.payment.findMany({
    where: {
      isMembershipApplied: true,
      verifiedPaymentIdentity: null,
    },
    select: {
      id: true,
      provider: true,
      providerTransactionId: true,
      utr: true,
    },
  });

  // Include already-populated identities so a partial/previous backfill cannot
  // hide a historical collision from this dry run.
  const existingIdentities = await prisma.payment.findMany({
    where: { verifiedPaymentIdentity: { not: null } },
    select: { id: true, verifiedPaymentIdentity: true },
  });

  const identities = new Map<string, string>();
  for (const payment of existingIdentities) {
    const identity = payment.verifiedPaymentIdentity;
    if (!identity) continue;
    const existingId = identities.get(identity);
    if (existingId && existingId !== payment.id) {
      throw new Error('Historical verified-payment identity collision detected. Resolve it manually before enabling approvals.');
    }
    identities.set(identity, payment.id);
  }

  const updates: Array<{ id: string; identity: string }> = [];
  for (const payment of payments) {
    const sourceReference = payment.providerTransactionId || payment.utr || '';
    if (!sourceReference) continue;
    const identity = payment.provider === 'PHONEPE'
      ? phonePePaymentIdentity(sourceReference)
      : manualPaymentIdentity(sourceReference);
    if (!identity) continue;
    const existingId = identities.get(identity);
    if (existingId && existingId !== payment.id) {
      throw new Error('Historical verified-payment identity collision detected. Resolve it manually before enabling approvals.');
    }
    identities.set(identity, payment.id);
    updates.push({ id: payment.id, identity });
  }

  console.log(`${apply ? 'Applying' : 'Dry run'}: ${updates.length} historical verified payment identities require backfill.`);
  if (!apply) {
    console.log('Dry run complete. No payment data was changed.');
    return;
  }

  await prisma.$transaction(
    updates.map((entry) => prisma.payment.update({
      where: { id: entry.id },
      data: { verifiedPaymentIdentity: entry.identity },
    }))
  );
  console.log(`Backfilled ${updates.length} verified payment identities.`);
}

main()
  .catch((error) => {
    console.error(`Verified-payment identity backfill failed: ${error instanceof Error ? error.message : 'Unknown error'}`);
    process.exitCode = 1;
  })
  .finally(async () => prisma.$disconnect());
