import { prisma } from '../../db/prisma.js';

export class PlansService {
  /**
   * Retrieves enabled public membership plans sorted by display order
   */
  static async getPublicPlans() {
    const plans = await prisma.plan.findMany({
      where: {
        isEnabled: true,
        isArchived: false,
      },
      orderBy: {
        displayOrder: 'asc',
      },
    });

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
