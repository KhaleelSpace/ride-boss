import { prisma } from '../../db/prisma.js';

const DEFAULT_PLANS = [
  { name: '1 Day Access', pricePaise: 2900, durationDays: 1, displayOrder: 1 },
  { name: '3 Days Access', pricePaise: 5900, durationDays: 3, displayOrder: 2 },
  { name: '7 Days Access', pricePaise: 9900, durationDays: 7, displayOrder: 3 },
  { name: '15 Days Access', pricePaise: 14900, durationDays: 15, displayOrder: 4 },
  { name: '30 Days Access', pricePaise: 24900, durationDays: 30, displayOrder: 5 },
] as const;

export class PlansService {
  private static seedPromise: Promise<void> | null = null;

  /**
   * Ensures the production database has the default enabled membership plans
   * when there are currently no active/non-archived plans. The in-process
   * single-flight guard prevents simultaneous startup/request callers from
   * running duplicate seed work on the same server instance.
   */
  static async seedDefaultPlansIfEmpty(): Promise<void> {
    if (this.seedPromise) return this.seedPromise;

    this.seedPromise = this.seedDefaultPlansIfEmptyInternal().finally(() => {
      this.seedPromise = null;
    });

    return this.seedPromise;
  }

  private static async seedDefaultPlansIfEmptyInternal(): Promise<void> {
    await prisma.$transaction(async (tx) => {
      const activePlanCount = await tx.plan.count({
        where: {
          isEnabled: true,
          isArchived: false,
        },
      });

      if (activePlanCount > 0) return;

      for (const plan of DEFAULT_PLANS) {
        const existing = await tx.plan.findFirst({
          where: { name: plan.name },
        });

        if (existing) {
          await tx.plan.update({
            where: { id: existing.id },
            data: {
              pricePaise: plan.pricePaise,
              durationDays: plan.durationDays,
              displayOrder: plan.displayOrder,
              isEnabled: true,
              isArchived: false,
            },
          });
        } else {
          await tx.plan.create({
            data: {
              name: plan.name,
              pricePaise: plan.pricePaise,
              durationDays: plan.durationDays,
              displayOrder: plan.displayOrder,
              isEnabled: true,
              isArchived: false,
            },
          });
        }
      }
    });
  }

  /**
   * Retrieves enabled public membership plans sorted by display order.
   * If production has no active plans, self-heal once and re-query so the
   * client receives real server-generated plan IDs.
   */
  static async getPublicPlans() {
    let plans = await prisma.plan.findMany({
      where: {
        isEnabled: true,
        isArchived: false,
      },
      orderBy: {
        displayOrder: 'asc',
      },
    });

    if (plans.length === 0) {
      await this.seedDefaultPlansIfEmpty();
      plans = await prisma.plan.findMany({
        where: {
          isEnabled: true,
          isArchived: false,
        },
        orderBy: {
          displayOrder: 'asc',
        },
      });
    }

    return plans.map((plan) => ({
      id: plan.id,
      name: plan.name,
      pricePaise: plan.pricePaise,
      priceRupees: Math.floor(plan.pricePaise / 100),
      durationDays: plan.durationDays,
      displayOrder: plan.displayOrder,
      formattedPrice: `₹${Math.floor(plan.pricePaise / 100)}`,
      formattedDuration: `${plan.durationDays} ${plan.durationDays === 1 ? 'Day' : 'Days'} Access`,
    }));
  }
}
