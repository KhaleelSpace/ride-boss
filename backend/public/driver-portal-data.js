export const MAX_DYNAMIC_RULES = 20;

export function parseAreaList(value) {
  const entries = Array.isArray(value) ? value : [value];
  const areas = [];

  for (const entry of entries) {
    const segments = String(entry ?? '')
      .replace(/\r\n?/g, '\n')
      .replace(/[;,|•]/g, '\n')
      .replace(/\s+-\s+/g, '\n')
      .split('\n');

    for (const segment of segments) {
      const area = segment.trim().replace(/^[-]\s+/, '').trim();
      if (area) areas.push(area);
    }
  }

  return areas;
}

export function formatAreaList(value) {
  return parseAreaList(value).join('\n');
}

export const STANDARD_FILTERS = [
  {
    number: 1,
    enabled: 'mainFilterEnabled',
    minimum: 'minFareRupees',
    pickup: 'maxPickupDistanceKm',
    drop: 'maxDropDistanceKm',
  },
  {
    number: 2,
    enabled: 'filter2Enabled',
    minimum: 'filter2MinFareRupees',
    pickup: 'filter2MaxPickupDistanceKm',
    drop: 'filter2MaxDropDistanceKm',
  },
  {
    number: 3,
    enabled: 'filter3Enabled',
    minimum: 'filter3MinFareRupees',
    pickup: 'filter3MaxPickupDistanceKm',
    drop: 'filter3MaxDropDistanceKm',
  },
  {
    number: 4,
    enabled: 'filter4Enabled',
    minimum: 'filter4MinFareRupees',
    pickup: 'filter4MaxPickupDistanceKm',
    drop: 'filter4MaxDropDistanceKm',
  },
  {
    number: 5,
    enabled: 'filter5Enabled',
    minimum: 'filter5MinFareRupees',
    pickup: 'filter5MaxPickupDistanceKm',
    drop: 'filter5MaxDropDistanceKm',
  },
  {
    number: 6,
    enabled: 'filter6Enabled',
    minimum: 'filter6MinFareRupees',
    pickup: 'filter6MaxPickupDistanceKm',
    drop: 'filter6MaxDropDistanceKm',
  },
];

const STANDARD_RULE_FIELDS = ['enabled', 'minimumRupees', 'maxPickupKm', 'maxDropKm'];

export function cloneJson(value) {
  return value == null ? value : JSON.parse(JSON.stringify(value));
}

export function withActivePage(draft, page) {
  return { ...draft, page };
}

export function emptySnapshot() {
  return {
    schemaVersion: 1,
    payload: {
      settings: {},
      goToGroups: [],
      noGoGroups: [],
      goToOrder: [],
      noGoOrder: [],
    },
  };
}

function mutableSnapshot(snapshot) {
  const copy = cloneJson(snapshot || emptySnapshot());
  if (!copy.payload || typeof copy.payload !== 'object' || Array.isArray(copy.payload)) {
    throw new TypeError('The saved user-data payload is not an object.');
  }
  if (!copy.payload.settings || typeof copy.payload.settings !== 'object' ||
      Array.isArray(copy.payload.settings)) {
    copy.payload.settings = {};
  }
  return copy;
}

function numberOrDefault(settings, key, fallback) {
  const value = settings[key];
  return typeof value === 'number' && Number.isFinite(value) ? value : fallback;
}

function enabledOrDefault(settings, key, fallback) {
  return typeof settings[key] === 'boolean' ? settings[key] : fallback;
}

export function legacyNormalRules(settings = {}) {
  return [2, 3, 4, 5, 6].map((number) => ({
    id: `legacy-filter-${number}`,
    enabled: enabledOrDefault(settings, `filter${number}Enabled`, false),
    minimumRupees: numberOrDefault(settings, `filter${number}MinFareRupees`, 80),
    maxPickupKm: numberOrDefault(settings, `filter${number}MaxPickupDistanceKm`, 0.7),
    maxDropKm: numberOrDefault(settings, `filter${number}MaxDropDistanceKm`, 6),
  }));
}

export function normalRules(settings = {}) {
  return Array.isArray(settings.additionalNormalFilters)
    ? cloneJson(settings.additionalNormalFilters)
    : legacyNormalRules(settings);
}

function setStandardRule(settings, filter, value) {
  const rules = Array.isArray(settings.additionalNormalFilters)
    ? cloneJson(settings.additionalNormalFilters)
    : null;
  if (!rules) return;

  const ruleIndex = filter.number - 2;
  while (rules.length < Math.max(5, ruleIndex + 1)) {
    const fallback = legacyNormalRules(settings)[rules.length];
    if (!fallback || rules.length >= MAX_DYNAMIC_RULES) {
      throw new RangeError('The Android limit of 20 Multiple Ride Filters has been reached.');
    }
    rules.push(fallback);
  }
  const existing = rules[ruleIndex];
  const next = { ...existing };
  if ('enabled' in value) next.enabled = value.enabled;
  if ('minimumRupees' in value) next.minimumRupees = value.minimumRupees;
  if ('maxPickupKm' in value) next.maxPickupKm = value.maxPickupKm;
  if ('maxDropKm' in value) next.maxDropKm = value.maxDropKm;
  rules[ruleIndex] = next;
  settings.additionalNormalFilters = rules;
}

export function updateStandardFilter(snapshot, filterNumber, value) {
  const filter = STANDARD_FILTERS.find((item) => item.number === filterNumber);
  if (!filter) throw new RangeError('Unknown standard filter.');
  if (!value || typeof value !== 'object') throw new TypeError('Filter changes must be an object.');

  const copy = mutableSnapshot(snapshot);
  const settings = copy.payload.settings;
  for (const [field, key] of Object.entries({
    enabled: filter.enabled,
    minimumRupees: filter.minimum,
    maxPickupKm: filter.pickup,
    maxDropKm: filter.drop,
  })) {
    if (Object.prototype.hasOwnProperty.call(value, field)) {
      settings[key] = value[field];
    }
  }

  if (filterNumber >= 2) setStandardRule(settings, filter, value);
  return copy;
}

export function updateSetting(snapshot, key, value) {
  const copy = mutableSnapshot(snapshot);
  copy.payload.settings[key] = cloneJson(value);
  return copy;
}

/**
 * Normalize NO GO actions to the supported Reject / Skip choices.
 * Old saved Ignore values have always meant "do not tap"; map them to Skip.
 */
export function normalizeNoGoPreferredAction(value) {
  return String(value || '').trim().toUpperCase() === 'REJECT' ? 'REJECT' : 'SKIP';
}

export function updatePayloadCollection(snapshot, key, value) {
  const copy = mutableSnapshot(snapshot);
  if (!Array.isArray(value)) throw new TypeError('Collection updates must be arrays.');
  copy.payload[key] = cloneJson(value);
  return copy;
}

function materializeNormalRules(settings) {
  const rules = Array.isArray(settings.additionalNormalFilters)
    ? cloneJson(settings.additionalNormalFilters)
    : legacyNormalRules(settings);
  const legacy = legacyNormalRules(settings);
  while (rules.length < 5) rules.push(legacy[rules.length]);
  return rules;
}

export function additionalRules(settings = {}, kind) {
  if (kind === 'normal') return normalRules(settings).slice(5);
  if (kind === 'extra') {
    return Array.isArray(settings.extraAmountFilters) ? cloneJson(settings.extraAmountFilters) : [];
  }
  throw new TypeError('Unknown DynamicFilterRule collection.');
}

export function allRules(settings = {}, kind) {
  if (kind === 'normal') return normalRules(settings);
  if (kind === 'extra') {
    return Array.isArray(settings.extraAmountFilters) ? cloneJson(settings.extraAmountFilters) : [];
  }
  throw new TypeError('Unknown DynamicFilterRule collection.');
}

export function addDynamicRule(snapshot, kind, id) {
  const copy = mutableSnapshot(snapshot);
  const settings = copy.payload.settings;
  const rules = kind === 'normal'
    ? materializeNormalRules(settings)
    : Array.isArray(settings.extraAmountFilters) ? cloneJson(settings.extraAmountFilters) : [];
  if (rules.length >= MAX_DYNAMIC_RULES) {
    return { snapshot: copy, added: false };
  }
  if (!id || rules.some((rule) => rule.id === id)) {
    throw new TypeError('A unique rule ID is required.');
  }
  rules.push({
    id,
    enabled: false,
    minimumRupees: null,
    maxPickupKm: null,
    maxDropKm: null,
  });
  if (kind === 'normal') settings.additionalNormalFilters = rules;
  else if (kind === 'extra') settings.extraAmountFilters = rules;
  else throw new TypeError('Unknown DynamicFilterRule collection.');
  return { snapshot: copy, added: true };
}

export function updateDynamicRule(snapshot, kind, id, key, value) {
  if (!STANDARD_RULE_FIELDS.includes(key)) throw new TypeError('Unsupported DynamicFilterRule field.');
  const copy = mutableSnapshot(snapshot);
  const settings = copy.payload.settings;
  const rules = kind === 'normal'
    ? materializeNormalRules(settings)
    : Array.isArray(settings.extraAmountFilters) ? cloneJson(settings.extraAmountFilters) : [];
  const offset = kind === 'normal' ? 5 : 0;
  const index = rules.findIndex((rule, ruleIndex) =>
    ruleIndex >= offset && rule && rule.id === id
  );
  if (index < 0) throw new RangeError('DynamicFilterRule not found.');
  rules[index] = { ...rules[index], [key]: value };
  if (kind === 'normal') settings.additionalNormalFilters = rules;
  else if (kind === 'extra') settings.extraAmountFilters = rules;
  else throw new TypeError('Unknown DynamicFilterRule collection.');
  return copy;
}

export function deleteDynamicRule(snapshot, kind, id) {
  const copy = mutableSnapshot(snapshot);
  const settings = copy.payload.settings;
  const rules = kind === 'normal'
    ? materializeNormalRules(settings)
    : Array.isArray(settings.extraAmountFilters) ? cloneJson(settings.extraAmountFilters) : [];
  const offset = kind === 'normal' ? 5 : 0;
  const index = rules.findIndex((rule, ruleIndex) =>
    ruleIndex >= offset && rule && rule.id === id
  );
  if (index < 0) return copy;
  rules.splice(index, 1);
  if (kind === 'normal') settings.additionalNormalFilters = rules;
  else if (kind === 'extra') settings.extraAmountFilters = rules;
  else throw new TypeError('Unknown DynamicFilterRule collection.');
  return copy;
}

export function moveDynamicRule(snapshot, kind, id, direction) {
  if (direction !== -1 && direction !== 1) throw new TypeError('Invalid rule movement.');
  const copy = mutableSnapshot(snapshot);
  const settings = copy.payload.settings;
  const rules = kind === 'normal'
    ? materializeNormalRules(settings)
    : Array.isArray(settings.extraAmountFilters) ? cloneJson(settings.extraAmountFilters) : [];
  const offset = kind === 'normal' ? 5 : 0;
  const index = rules.findIndex((rule, ruleIndex) =>
    ruleIndex >= offset && rule && rule.id === id
  );
  const target = index + direction;
  if (index < 0 || target < offset || target >= rules.length) return copy;
  [rules[index], rules[target]] = [rules[target], rules[index]];
  if (kind === 'normal') settings.additionalNormalFilters = rules;
  else if (kind === 'extra') settings.extraAmountFilters = rules;
  else throw new TypeError('Unknown DynamicFilterRule collection.');
  return copy;
}

export function validateChangedRules(previousSnapshot, nextSnapshot) {
  const before = previousSnapshot?.payload?.settings || {};
  const after = nextSnapshot?.payload?.settings || {};
  for (const kind of ['normal', 'extra']) {
    const oldRules = allRules(before, kind);
    const newRules = allRules(after, kind);
    const oldById = new Map(oldRules.map((rule) => [rule.id, rule]));
    for (const rule of newRules) {
      if (!rule || typeof rule.id !== 'string') {
        return 'Each DynamicFilterRule must keep its existing ID.';
      }
      const old = oldById.get(rule.id);
      if (old && JSON.stringify(old) === JSON.stringify(rule)) continue;
      const values = [rule.minimumRupees, rule.maxPickupKm, rule.maxDropKm];
      if (!values.some((value) => value !== null && value !== undefined)) {
        return 'Enter at least one value for each new or edited rule.';
      }
      if (values.some((value) => value !== null && value !== undefined &&
          (typeof value !== 'number' || !Number.isFinite(value) || value < 0))) {
        return 'Filter values must be valid non-negative numbers.';
      }
    }
  }
  return null;
}


export function defaultAreaGroupName(kind, index) {
  const category = kind === 'goto' ? 'GO TO' : 'NO GO';
  const safeIndex = Number.isInteger(index) && index >= 0 ? index : 0;
  return `${category} GROUP ${String(safeIndex + 1).padStart(2, '0')}`;
}

export function isAutoGeneratedAreaGroupName(name, kind) {
  const category = kind === 'goto' ? 'GO TO' : 'NO GO';
  const value = String(name ?? '').trim();
  if (!value || value.toLowerCase() === `new ${category} group`.toLowerCase()) return true;
  const numberedPrefix = `${category} GROUP `;
  return value.toUpperCase().startsWith(numberedPrefix) &&
    /^\d+$/.test(value.slice(numberedPrefix.length));
}

export function renumberAutoGeneratedAreaGroupNames(groups, kind) {
  if (!Array.isArray(groups)) return [];
  return groups.map((group, index) => {
    if (!group || typeof group !== 'object' ||
        !isAutoGeneratedAreaGroupName(group.name, kind)) return group;
    return { ...group, name: defaultAreaGroupName(kind, index) };
  });
}

export function insertAreaGroupAtTop(groups, order, newGroup, kind) {
  const nextGroups = [...(Array.isArray(groups) ? groups : []), newGroup];
  const validIds = new Set(nextGroups.map((group) => group?.id).filter((id) => typeof id === 'string'));
  const existingOrder = Array.isArray(order)
    ? order.filter((id) => validIds.has(id) && id !== newGroup.id)
    : [];
  const seen = new Set(existingOrder);
  const missingIds = nextGroups
    .map((group) => group?.id)
    .filter((id) => typeof id === 'string' && id !== newGroup.id && !seen.has(id));
  const orderedIds = [newGroup.id, ...existingOrder, ...missingIds];
  const byId = new Map(nextGroups.map((group) => [group.id, group]));
  const ordered = orderedIds.map((id) => byId.get(id)).filter(Boolean);
  const namedGroups = renumberAutoGeneratedAreaGroupNames(ordered, kind);
  return { groups: namedGroups, order: namedGroups.map((group) => group.id) };
}

export async function fetchUserData(fetchImpl = fetch) {
  const response = await fetchImpl('/api/v1/web/user-data', {
    method: 'GET',
    credentials: 'same-origin',
    cache: 'no-store',
  });
  const body = await response.json();
  if (!response.ok || body.success !== true) {
    throw new Error(body.error?.message || 'Could not load saved Ride Boss settings.');
  }
  return {
    snapshot: body.data || emptySnapshot(),
    revision: Number.isSafeInteger(body.revision) ? body.revision : 0,
  };
}

export async function saveUserData(fetchImpl = fetch, snapshot, expectedRevision) {
  const response = await fetchImpl('/api/v1/web/user-data', {
    method: 'PUT',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      schemaVersion: snapshot.schemaVersion || 1,
      expectedRevision,
      payload: snapshot.payload,
    }),
  });
  const body = await response.json();
  if (response.status === 409) {
    return {
      kind: 'conflict',
      snapshot: body.data || null,
      revision: Number.isSafeInteger(body.revision) ? body.revision : 0,
    };
  }
  if (!response.ok || body.success !== true) {
    throw new Error(body.error?.message || 'Could not save Ride Boss settings.');
  }
  return {
    kind: 'saved',
    snapshot: body.data,
    revision: Number.isSafeInteger(body.revision)
      ? body.revision
      : Number(body.data?.revision) || expectedRevision + 1,
  };
}
