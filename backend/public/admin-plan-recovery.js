// Shared, dependency-free helpers for the Ride Boss Admin payment-recovery plan selector.
(function (root) {
  function activeRecoveryPlans(catalog) {
    if (!Array.isArray(catalog)) return [];
    return catalog.filter((plan) =>
      plan && plan.isEnabled === true && plan.isArchived !== true &&
      typeof plan.id === 'string' && plan.id.trim() &&
      typeof plan.name === 'string' && plan.name.trim() &&
      Number.isSafeInteger(plan.durationDays) && plan.durationDays > 0 &&
      Number.isSafeInteger(plan.pricePaise) && plan.pricePaise > 0
    ).sort((a, b) =>
      (Number(a.displayOrder) || 0) - (Number(b.displayOrder) || 0) ||
      a.durationDays - b.durationDays ||
      a.name.localeCompare(b.name)
    );
  }

  function recoveryPlanLabel(plan) {
    return `${plan.name} — ₹${(plan.pricePaise / 100).toLocaleString('en-IN', {
      minimumFractionDigits: 0,
      maximumFractionDigits: 2,
    })}`;
  }

  root.RideBossAdminRecovery = Object.freeze({
    activeRecoveryPlans,
    recoveryPlanLabel,
  });
})(typeof window !== 'undefined' ? window : globalThis);
