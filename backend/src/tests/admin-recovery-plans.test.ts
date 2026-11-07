import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const readPublic = (name: string) =>
  readFileSync(new URL(`../../public/${name}`, import.meta.url), 'utf8');

function recoveryHelpers() {
  const context: { window: Record<string, any> } = { window: {} };
  vm.runInNewContext(readPublic('admin-plan-recovery.js'), context, {
    filename: 'admin-plan-recovery.js',
  });
  return context.window.RideBossAdminRecovery as {
    activeRecoveryPlans(catalog: unknown): any[];
    recoveryPlanLabel(plan: any): string;
  };
}

const plans = [
  { id: 'p30', name: '30 Days Access', durationDays: 30, pricePaise: 24900, displayOrder: 5, isEnabled: true },
  { id: 'p7', name: '7 Days Access', durationDays: 7, pricePaise: 9900, displayOrder: 3, isEnabled: true },
  { id: 'p3', name: '3 Days Access', durationDays: 3, pricePaise: 5900, displayOrder: 2, isEnabled: true },
  { id: 'p1', name: '1 Day Access', durationDays: 1, pricePaise: 2900, displayOrder: 1, isEnabled: true },
  { id: 'p15', name: '15 Days Access', durationDays: 15, pricePaise: 14900, displayOrder: 4, isEnabled: true },
  { id: 'disabled', name: '2 Days Access', durationDays: 2, pricePaise: 5000, displayOrder: 0, isEnabled: false },
];

test('Payment recovery shows all current enabled paid plans in live display order', () => {
  const h = recoveryHelpers();
  const active = h.activeRecoveryPlans(plans);
  assert.deepEqual(Array.from(active, p => p.id), ['p1', 'p3', 'p7', 'p15', 'p30']);
  assert.deepEqual(Array.from(active, p => h.recoveryPlanLabel(p)), [
    '1 Day Access — ₹29',
    '3 Days Access — ₹59',
    '7 Days Access — ₹99',
    '15 Days Access — ₹149',
    '30 Days Access — ₹249',
  ]);
});

test('Payment recovery excludes disabled, free, invalid, and archived catalog entries', () => {
  const h = recoveryHelpers();
  const catalog = [
    ...plans,
    { id: 'free', name: 'Free Plan', durationDays: 1, pricePaise: 0, displayOrder: 5, isEnabled: true },
    { id: 'invalid', name: 'Invalid', durationDays: 0, pricePaise: 100, isEnabled: true },
    { id: 'archived', name: 'Archived', durationDays: 2, pricePaise: 5000, isEnabled: false, isArchived: true },
  ];
  assert.deepEqual(Array.from(h.activeRecoveryPlans(catalog), p => p.id), ['p1', 'p3', 'p7', 'p15', 'p30']);
  assert.equal(h.activeRecoveryPlans(null).length, 0);
  assert.equal(h.activeRecoveryPlans({ plans }).length, 0);
});

test('A changed active plan price is displayed from the API without a client release', () => {
  const h = recoveryHelpers();
  const updated = { ...plans[1], pricePaise: 10500 };
  assert.equal(h.recoveryPlanLabel(updated), '7 Days Access — ₹105');
});

test('Recovery modal fetches live plans and never grants using a hardcoded plan list', () => {
  const src = readPublic('admin.js');
  assert.match(src, /const loadRecoveryPlans = async \(\) =>/);
  assert.match(src, /apiCall\('\/admin\/plans', \{ cache: 'no-store' \}\)/);
  assert.match(src, /activeRecoveryPlans\(catalog\)/);
  // Never silently pick an unrelated plan for a customer's manual recovery.
  assert.doesNotMatch(src, /setRecoveryPlanId\(enabled\[0\]\.id\)/);
  assert.match(src, /Select purchased plan/);
  assert.match(src, /disabled=\{loading \|\| recoveryPlansLoading \|\| !recoveryPlanId \|\| !recoveryUtr\.trim\(\)\}/);
  assert.match(src, /livePlan\.pricePaise !== selectedPlan\.pricePaise/);
  assert.match(src, /durationDays: livePlan\.durationDays/);
  assert.doesNotMatch(src, /const planCatalog = \{/);
  assert.doesNotMatch(src, /<option value=\{3\}>3 Days/);
});

test('Installed Admin PWA version is refreshed to load the dynamic recovery helper', () => {
  const html = readPublic('index.html');
  const sw = readPublic('sw.js');
  assert.match(html, /admin-plan-recovery\.js\?v=20261102-live-plans/);
  assert.match(html, /admin\.js\?v=20261107-five-plan-catalog/);
  assert.match(sw, /rb-admin-v2\.12-five-plan-catalog/);
  assert.match(sw, /admin-plan-recovery\.js\?v=20261102-live-plans/);
  assert.match(sw, /admin\.js\?v=20261107-five-plan-catalog/);
});
