import {
  MAX_DYNAMIC_RULES,
  STANDARD_FILTERS,
  addDynamicRule,
  additionalRules,
  allRules,
  cloneJson,
  deleteDynamicRule,
  emptySnapshot,
  formatAreaList,
  parseAreaList,
  fetchUserData,
  moveDynamicRule,
  saveUserData,
  updateDynamicRule,
  updatePayloadCollection,
  updateSetting,
  updateStandardFilter,
  validateChangedRules,
  withActivePage,
} from '/driver-portal-data.js?v=phase2c-2';

const root = document.getElementById('portal-root');
const pages = {
  dashboard: ['Dashboard', 'Your Ride Boss settings at a glance'],
  home: ['Home Page Settings', 'Manage the first three independent ride filters'],
  filters: ['Filters', 'Manage Ride Filters 4–6 and Android DynamicFilterRules'],
  goto: ['GO TO Areas', 'Your saved area groups remain in this shared snapshot'],
  nogo: ['NO GO Areas', 'Your saved exclusions remain in this shared snapshot'],
  admin: ['Admin Settings', 'Pickup rejection preferences for the authorized pilot account'],
};

const state = {
  page: location.hash.slice(1) in pages ? location.hash.slice(1) : 'dashboard',
  user: null,
  authorization: null,
  snapshot: null,
  acknowledgedSnapshot: null,
  revision: 0,
  dirty: false,
  saving: false,
  conflict: null,
  status: 'loading',
  statusMessage: 'Loading account…',
  error: '',
  googleClientId: '',
  loading: true,
};

const filterDefaults = {
  1: { enabled: true, minimum: 80, pickup: 0.7, drop: 6 },
  2: { enabled: false, minimum: 80, pickup: 0.7, drop: 6 },
  3: { enabled: false, minimum: 80, pickup: 0.7, drop: 6 },
  4: { enabled: false, minimum: 80, pickup: 0.7, drop: 6 },
  5: { enabled: false, minimum: 80, pickup: 0.7, drop: 6 },
  6: { enabled: false, minimum: 80, pickup: 0.7, drop: 6 },
};

function escapeHtml(value) {
  return String(value ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function settings() {
  return state.snapshot?.payload?.settings || {};
}

function toast(message, error = false) {
  document.querySelector('.toast')?.remove();
  const element = document.createElement('div');
  element.className = `toast${error ? ' error' : ''}`;
  element.setAttribute('role', error ? 'alert' : 'status');
  element.textContent = message;
  document.body.append(element);
  window.setTimeout(() => element.remove(), 4200);
}

function markChanged(nextSnapshot) {
  state.snapshot = nextSnapshot;
  state.dirty = true;
  state.status = 'unsaved';
  state.statusMessage = 'Unsaved changes';
  state.error = '';
  render();
}

function updateField(key, value) {
  markChanged(updateSetting(state.snapshot, key, value));
}

function isOwnerAdmin() {
  return state.authorization?.authorized === true &&
    state.authorization?.role === 'SUPER_ADMIN';
}

function navigateTo(page, updateAddress = true) {
  let targetPage = page in pages ? page : 'dashboard';
  if (targetPage === 'admin' && !isOwnerAdmin()) {
    targetPage = 'dashboard';
    history.replaceState(null, '', '#dashboard');
  } else if (updateAddress) {
    history.replaceState(null, '', `#${targetPage}`);
  }
  Object.assign(state, withActivePage(state, targetPage));
  root.querySelector('#portal-sidebar')?.classList.remove('open');
  render();
}

function pageNav() {
  const items = [
    ['dashboard', '◈', 'Dashboard'],
    ['home', '⌂', 'Home Page Settings'],
    ['filters', '◉', 'Filters'],
    ['goto', '↗', 'GO TO Areas'],
    ['nogo', '⊘', 'NO GO Areas'],
  ];
  if (isOwnerAdmin()) items.push(['admin', '⚙', 'Admin Settings']);
  return items.map(([id, icon, label]) => `
    <button class="nav-button${state.page === id ? ' active' : ''}" type="button" data-page="${id}">
      <span class="nav-icon" aria-hidden="true">${icon}</span><span>${label}</span>
    </button>`).join('');
}

function renderLogin() {
  root.innerHTML = `
    <main class="login-wrap">
      <section class="login-card">
        <div class="brand-mark" aria-hidden="true">RB</div>
        <div class="eyebrow">Ride Boss Driver Portal</div>
        <h1>Your settings,<br>in sync.</h1>
        <p>Sign in with the same Google account you use for Ride Boss on your Android app. This browser session is separate from the Android app.</p>
        <div id="google-button" class="google-wrap" aria-label="Continue with Google"></div>
        <div id="login-message" class="notice${state.error ? ' error' : ''}" role="status">
          ${escapeHtml(state.error || (state.googleClientId
            ? 'Use the Google account linked to your Ride Boss app to continue.'
            : 'Website Google sign-in is not configured for this environment.'))}
        </div>
      </section>
    </main>`;
}

function renderStatus() {
  let stateName = state.status;
  let message = state.statusMessage;
  if (state.conflict) {
    stateName = 'conflict';
    message = 'Conflict needs your choice';
  } else if (state.saving) {
    stateName = 'saving';
    message = 'Saving…';
  } else if (state.dirty) {
    stateName = 'unsaved';
    message = 'Unsaved changes';
  }
  return `<span class="sync-chip" data-state="${escapeHtml(stateName)}" aria-live="polite">
    <span class="sync-dot"></span>${escapeHtml(message)}
  </span>`;
}

function renderConflict() {
  if (!state.conflict) return '';
  const latestRevision = state.conflict.revision;
  return `
    <section class="panel conflict-panel" aria-labelledby="conflict-heading">
      <div class="panel-heading">
        <div>
          <h2 id="conflict-heading">Another device saved newer settings</h2>
          <p>Your website edits are still preserved here. Choose which complete snapshot to keep; the portal will not merge them automatically.</p>
        </div>
        <span class="pill">Server revision ${latestRevision}</span>
      </div>
      <div class="conflict-actions">
        <button class="button secondary" type="button" data-action="use-server">Use Latest Server Version</button>
        <button class="button" type="button" data-action="keep-website">Keep Website Changes</button>
      </div>
      ${state.error ? `<p class="notice error" role="alert">${escapeHtml(state.error)}</p>` : ''}
    </section>`;
}

function standardValue(filter, field) {
  if (filter.number >= 2 && Array.isArray(settings().additionalNormalFilters)) {
    const rule = settings().additionalNormalFilters[filter.number - 2];
    if (rule) {
      const ruleKey = {
        enabled: 'enabled',
        minimum: 'minimumRupees',
        pickup: 'maxPickupKm',
        drop: 'maxDropKm',
      }[field];
      if (Object.prototype.hasOwnProperty.call(rule, ruleKey)) return rule[ruleKey];
    }
  }
  const key = filter[field];
  if (Object.prototype.hasOwnProperty.call(settings(), key)) return settings()[key];
  return filterDefaults[filter.number][field === 'enabled' ? 'enabled' : field === 'minimum' ? 'minimum' : field === 'pickup' ? 'pickup' : 'drop'];
}

function numberField(label, key, value, filterNumber) {
  const text = value === null || value === undefined ? '' : escapeHtml(value);
  return `
    <div class="field">
      <label for="${escapeHtml(key)}-${filterNumber}">${label}</label>
      <input id="${escapeHtml(key)}-${filterNumber}" type="number" min="0" step="any"
        data-standard-number="${filterNumber}" data-standard-field="${key}" value="${text}" inputmode="decimal">
    </div>`;
}

function renderStandardCard(filter) {
  const enabled = standardValue(filter, 'enabled');
  return `
    <article class="filter-card standard-filter-card">
      <div class="filter-card-head">
        <h3>Ride Filter ${filter.number}</h3>
        <span class="filter-tag">${filter.number === 1 ? 'Primary' : 'Independent'}</span>
      </div>
      <div class="switch-row" style="margin-top:17px">
        <div class="switch-label"><strong>Filter ${filter.number} status</strong><span>Enable this filter independently</span></div>
        <label class="switch" aria-label="Ride Filter ${filter.number} enabled">
          <input type="checkbox" data-standard-toggle="${filter.number}" ${enabled ? 'checked' : ''}>
          <span class="switch-track"></span>
        </label>
      </div>
      <div class="rule-fields">
        ${numberField('Minimum fare (INR)', filter.minimum, standardValue(filter, 'minimum'), filter.number)}
        ${numberField('Max pickup (km)', filter.pickup, standardValue(filter, 'pickup'), filter.number)}
        ${numberField('Max drop (km)', filter.drop, standardValue(filter, 'drop'), filter.number)}
      </div>
    </article>`;
}

function renderHomePage() {
  return `
    <section class="hero page-hero page-hero-home">
      <div>
        <div class="hero-kicker">Home Page Settings</div>
        <h2>Set the boundaries for your next ride.</h2>
        <p>Ride Filters 1–3 are independent Android settings. Changes are saved to your account snapshot only when you choose Save.</p>
      </div>
      <div class="hero-art" aria-hidden="true"><span>RB</span></div>
    </section>
    <section class="panel settings-panel home-filter-panel">
      <div class="panel-heading"><div><h2>Ride Filters 1–3</h2><p>Each filter has its own switch, minimum fare and distance limits.</p></div></div>
      <div class="filter-grid">${STANDARD_FILTERS.slice(0, 3).map(renderStandardCard).join('')}</div>
    </section>`;
}

function ruleField(label, key, value, collection, ruleId) {
  const id = `${collection}-${ruleId}-${key}`;
  return `<div class="field">
    <label for="${escapeHtml(id)}">${label}</label>
    <input id="${escapeHtml(id)}" type="number" min="0" step="any" inputmode="decimal"
      data-rule-collection="${collection}" data-rule-id="${escapeHtml(ruleId)}" data-rule-key="${key}"
      value="${value === null || value === undefined ? '' : escapeHtml(value)}">
  </div>`;
}

function renderDynamicCollection(kind, title, description) {
  const rules = additionalRules(settings(), kind);
  const all = allRules(settings(), kind);
  const total = all.length;
  const overLimit = total > MAX_DYNAMIC_RULES;
  const canAdd = total < MAX_DYNAMIC_RULES && !state.saving && !state.conflict;
  const rulesMarkup = rules.map((rule, index) => {
    const visibleIndex = index + 1;
    const moveUpDisabled = index === 0;
    const moveDownDisabled = index === rules.length - 1;
    return `
      <article class="rule-card">
        <div class="rule-head">
          <h3><span class="rule-index">${visibleIndex}</span>${kind === 'normal' ? `Multiple Ride Filter ${visibleIndex}` : `Extra Amount Filter ${visibleIndex}`}</h3>
          <div class="rule-actions">
            <button class="button secondary small icon-button" type="button" aria-label="Move up"
              data-action="rule-move" data-kind="${kind}" data-rule-id="${escapeHtml(rule.id)}" data-direction="-1" ${moveUpDisabled ? 'disabled' : ''}>↑</button>
            <button class="button secondary small icon-button" type="button" aria-label="Move down"
              data-action="rule-move" data-kind="${kind}" data-rule-id="${escapeHtml(rule.id)}" data-direction="1" ${moveDownDisabled ? 'disabled' : ''}>↓</button>
            <button class="button danger small" type="button" data-action="rule-delete" data-kind="${kind}" data-rule-id="${escapeHtml(rule.id)}">Delete</button>
          </div>
        </div>
        <div class="rule-fields">
          ${ruleField('Minimum fare (INR)', 'minimumRupees', rule.minimumRupees, kind, rule.id)}
          ${ruleField('Max pickup (km)', 'maxPickupKm', rule.maxPickupKm, kind, rule.id)}
          ${ruleField('Max drop (km)', 'maxDropKm', rule.maxDropKm, kind, rule.id)}
        </div>
        <label class="rule-enabled">
          <input type="checkbox" data-rule-collection="${kind}" data-rule-id="${escapeHtml(rule.id)}"
            data-rule-key="enabled" ${rule.enabled ? 'checked' : ''}>
          Enabled
        </label>
      </article>`;
  }).join('');
  const usedText = kind === 'normal'
    ? `${rules.length} additional entries; ${Math.min(total, MAX_DYNAMIC_RULES)}/${MAX_DYNAMIC_RULES} Android rule slots used`
    : `${total}/${MAX_DYNAMIC_RULES} Android rule slots used`;
  return `
    <section class="panel settings-panel dynamic-panel dynamic-panel-${kind}">
      <div class="panel-heading">
        <div><h2>${title}</h2><p>${description}</p><p class="field-hint">${usedText}</p></div>
        <button class="button secondary" type="button" data-action="rule-add" data-kind="${kind}" ${canAdd ? '' : 'disabled'}>＋ Add rule</button>
      </div>
      ${overLimit ? `<div class="limit-note">This saved collection already has ${total} entries, above Android's ${MAX_DYNAMIC_RULES}-rule limit. All entries are kept; adding is disabled until the list is reduced.</div>` : ''}
      ${rules.length ? `<div class="rule-list">${rulesMarkup}</div>` : `<div class="empty-state">No additional rules yet. Add one to configure another Android rule.</div>`}
      ${kind === 'normal' ? `<p class="field-hint">The first five Android DynamicFilterRule entries are managed above as Ride Filters 2–6. Their IDs, order and any extra properties are retained.</p>` : ''}
    </section>`;
}

function renderFiltersPage() {
  return `
    <section class="hero page-hero page-hero-filters">
      <div>
        <div class="hero-kicker">Filter Controls</div>
        <h2>Every filter stays in its own lane.</h2>
        <p>Ride Filters 4–6, Multiple Ride Filters and Extra Amount Filters use the Android snapshot fields and rule order.</p>
      </div>
      <div class="hero-art" aria-hidden="true"><span>6+</span></div>
    </section>
    <section class="panel settings-panel standard-filters-panel">
      <div class="panel-heading"><div><h2>Ride Filters 4–6</h2><p>These controls stay independent from Ride Filters 1–3 and each other.</p></div></div>
      <div class="filter-grid">${STANDARD_FILTERS.slice(3).map(renderStandardCard).join('')}</div>
    </section>
    ${renderDynamicCollection('normal', 'Multiple Ride Filters', 'Manage additional normal DynamicFilterRule objects after the five standard entries for Filters 2–6.')}
    ${renderDynamicCollection('extra', 'Extra Amount Filters', 'These rules use the existing Android extraAmountFilters collection.')}`;
}

function orderedGroups(groups, order) {
  if (!Array.isArray(groups)) return [];
  const rank = new Map((Array.isArray(order) ? order : []).map((id, index) => [id, index]));
  return groups.map((group, originalIndex) => ({ group, originalIndex }))
    .sort((a, b) => {
      const ar = rank.has(a.group.id) ? rank.get(a.group.id) : Number.MAX_SAFE_INTEGER;
      const br = rank.has(b.group.id) ? rank.get(b.group.id) : Number.MAX_SAFE_INTEGER;
      return ar - br || a.originalIndex - b.originalIndex;
    }).map((entry) => entry.group);
}

function renderGroup(group, kind, visibleIndex, total) {
  const enabledKey = 'isEnabled';
  const goTo = kind === 'goto';
  const areas = parseAreaList(group.areas);
  const groupName = group.name || (goTo ? 'GO TO group' : 'NO GO group');
  const areaChips = areas.length
    ? areas.map((area) => '<span class="area-chip">' + escapeHtml(area) + '</span>').join('')
    : '<span class="area-empty">No areas added yet. Add area names below.</span>';
  const actionOptions = ['REJECT', 'SKIP', 'IGNORE'].map((action) =>
    '<option value="' + action + '" ' + (group.preferredAction === action ? 'selected' : '') + '>' + action + '</option>'
  ).join('');
  const actionSelect = goTo ? '' : [
    '<div class="group-preference">',
    '  <div class="group-preference-copy"><span class="group-overline">NO GO RESPONSE</span><strong>Preferred action</strong></div>',
    '  <div class="field">',
    '    <label for="action-' + escapeHtml(group.id) + '">Choose action</label>',
    '    <select id="action-' + escapeHtml(group.id) + '" data-group-kind="' + kind + '" data-group-id="' + escapeHtml(group.id) + '" data-group-field="preferredAction">',
    actionOptions,
    '    </select>',
    '  </div>',
    '</div>',
  ].join('');
  const enabled = Boolean(group.isEnabled);

  return [
    '<article class="group-card group-card-' + kind + '">',
    '  <div class="group-card-heading">',
    '    <div class="group-identity">',
    '      <span class="group-symbol" aria-hidden="true">' + (goTo ? '↗' : '⊘') + '</span>',
    '      <div class="group-identity-copy">',
    '        <span class="group-overline">' + (goTo ? 'GO TO' : 'NO GO') + ' GROUP ' + String(visibleIndex + 1).padStart(2, '0') + '</span>',
    '        <input id="group-name-' + escapeHtml(group.id) + '" class="group-name-input" type="text" maxlength="100"',
    '          value="' + escapeHtml(group.name || '') + '" placeholder="' + (goTo ? 'Name this GO TO group' : 'Name this NO GO group') + '"',
    '          aria-label="Group name" data-group-kind="' + kind + '" data-group-id="' + escapeHtml(group.id) + '" data-group-field="name">',
    '      </div>',
    '    </div>',
    '    <div class="area-count"><strong>' + areas.length + '</strong><span>' + (areas.length === 1 ? 'Area' : 'Areas') + '</span></div>',
    '  </div>',
    '  <div class="group-area-section">',
    '    <div class="group-section-heading"><strong>AREAS IN THIS GROUP</strong><span>Saved area list</span></div>',
    '    <div class="area-chip-list" aria-label="Areas in ' + escapeHtml(groupName) + '">' + areaChips + '</div>',
    '    <div class="field group-area-field">',
    '      <label for="group-areas-' + escapeHtml(group.id) + '">Edit area list <span>One area per line</span></label>',
    '      <textarea id="group-areas-' + escapeHtml(group.id) + '" class="group-area-textarea" data-group-kind="' + kind + '" data-group-id="' + escapeHtml(group.id) + '" data-group-field="areas">' + escapeHtml(formatAreaList(areas)) + '</textarea>',
    '    </div>',
    '  </div>',
    actionSelect,
    '  <div class="group-card-footer">',
    '    <div class="group-enabled-control">',
    '      <span class="group-enabled-label">Enabled</span>',
    '      <label class="switch" aria-label="Enable ' + escapeHtml(groupName) + '">',
    '        <input type="checkbox" data-group-kind="' + kind + '" data-group-id="' + escapeHtml(group.id) + '" data-group-field="' + enabledKey + '" ' + (enabled ? 'checked' : '') + '>',
    '        <span class="switch-track"></span>',
    '      </label>',
    '      <span class="group-enabled-state">' + (enabled ? 'ON' : 'OFF') + '</span>',
    '    </div>',
    '    <div class="group-actions">',
    '      <button class="button secondary small" type="button" data-action="group-move" data-kind="' + kind + '" data-group-id="' + escapeHtml(group.id) + '" data-direction="-1" ' + (visibleIndex === 0 ? 'disabled' : '') + '>↑ Move up</button>',
    '      <button class="button secondary small" type="button" data-action="group-move" data-kind="' + kind + '" data-group-id="' + escapeHtml(group.id) + '" data-direction="1" ' + (visibleIndex === total - 1 ? 'disabled' : '') + '>↓ Move down</button>',
    '      <button class="button danger small" type="button" data-action="group-delete" data-kind="' + kind + '" data-group-id="' + escapeHtml(group.id) + '">Delete</button>',
    '    </div>',
    '  </div>',
    '</article>',
  ].join('');
}

function renderAreasPage(kind) {
  const goTo = kind === 'goto';
  const groupKey = goTo ? 'goToGroups' : 'noGoGroups';
  const orderKey = goTo ? 'goToOrder' : 'noGoOrder';
  const groups = orderedGroups(state.snapshot.payload[groupKey], state.snapshot.payload[orderKey]);
  const title = goTo ? 'GO TO Areas' : 'NO GO Areas';
  const masterKey = goTo ? 'goToGroupsMasterEnabled' : 'noGoGroupsMasterEnabled';
  const masterEnabled = settings()[masterKey] !== false;
  const category = goTo ? 'GO TO' : 'NO GO';
  const detail = goTo
    ? 'Organize the pickup locations you prefer into clear, easy-to-scan groups.'
    : 'Keep pickup locations you want to avoid organized into separate groups.';
  return [
    '<section class="hero area-hero area-hero-' + kind + '">',
    '  <div><div class="hero-kicker">Area Preferences</div><h2>' + (goTo ? 'Choose the places worth going to.' : 'Keep excluded pickup zones clear.') + '</h2>',
    '    <p>' + detail + ' Your changes continue to use the same revision-aware settings snapshot.</p></div>',
    '  <div class="hero-art" aria-hidden="true"><span>' + (goTo ? 'GO' : 'NO') + '</span></div>',
    '</section>',
    '<section class="panel area-management-panel area-management-panel-' + kind + '">',
    '  <div class="panel-heading area-panel-heading">',
    '    <div><span class="area-panel-eyebrow">AREA COLLECTIONS</span><h2>' + title + '</h2>',
    '      <p>Manage your saved ' + (goTo ? 'destination' : 'excluded area') + ' groups.</p>',
    '      <span class="area-panel-count">' + groups.length + ' saved ' + (groups.length === 1 ? 'group' : 'groups') + '</span></div>',
    '    <button class="button" type="button" data-action="group-add" data-kind="' + kind + '">＋ Add ' + category + ' group</button>',
    '  </div>',
    '  <div class="area-master-card area-master-card-' + kind + '">',
    '    <div class="area-master-info">',
    '      <span class="area-master-icon" aria-hidden="true">' + (goTo ? '↗' : '⊘') + '</span>',
    '      <div class="area-master-copy"><span class="group-overline">MASTER CONTROL</span><strong>All ' + category + ' groups</strong>',
    '        <small>' + (goTo ? 'Enable or pause your preferred pickup-area groups together.' : 'Enable or pause your excluded pickup-area groups together.') + '</small></div>',
    '    </div>',
    '    <div class="area-master-control">',
    '      <span class="area-master-status ' + (masterEnabled ? 'is-on' : 'is-off') + '">' + (masterEnabled ? 'ON' : 'OFF') + '</span>',
    '      <label class="switch" aria-label="' + title + ' master switch"><input type="checkbox" data-setting-toggle="' + masterKey + '" ' + (masterEnabled ? 'checked' : '') + '><span class="switch-track"></span></label>',
    '    </div>',
    '  </div>',
    '  <div class="area-list-heading"><div><h3>Saved ' + (goTo ? 'destinations' : 'excluded areas') + '</h3>',
    '    <p>Each group keeps its own area list and Enabled setting.</p></div><span>' + groups.length + ' ' + (groups.length === 1 ? 'group' : 'groups') + '</span></div>',
    groups.length
      ? '<div class="group-list group-grid group-grid-' + kind + '">' + groups.map((group, index) => renderGroup(group, kind, index, groups.length)).join('') + '</div>'
      : '<div class="empty-state area-empty-state">No ' + category + ' groups saved yet. Add a group to start organizing your areas.</div>',
    '</section>',
  ].join('');
}

function renderAdminPage() {
  const blocked = Array.isArray(settings().adminPickupBlockedLocations)
    ? settings().adminPickupBlockedLocations
    : [];
  return `
    <section class="hero page-hero page-hero-admin">
      <div><div class="hero-kicker">Admin Settings</div><h2>Keep pickup safeguards explicit.</h2>
        <p>These existing Admin-only preferences are stored unchanged in your Ride Boss settings snapshot.</p></div>
      <div class="hero-art" aria-hidden="true"><span>+</span></div>
    </section>
    <section class="panel settings-panel admin-toggle-panel">
      <div class="panel-heading"><div><h2>Auto Reject Pickup Orders</h2><p>Uses the existing Android Admin setting; Android requires at least one blocked location before this setting can take effect.</p></div></div>
      <div class="switch-row">
        <div class="switch-label"><strong>Auto Reject Pickup Orders</strong><span>Turn the existing pickup rejection preference ON or OFF</span></div>
        <label class="switch" aria-label="Auto Reject Pickup Orders">
          <input type="checkbox" data-setting-toggle="adminPickupRejectEnabled" ${settings().adminPickupRejectEnabled ? 'checked' : ''}>
          <span class="switch-track"></span>
        </label>
      </div>
    </section>
    <section class="panel settings-panel admin-locations-panel">
      <div class="panel-heading"><div><h2>Admin Pickup Blocked Locations</h2><p>Keep one location per line. Existing values remain untouched until you edit this field.</p></div></div>
      <div class="field">
        <label for="admin-blocked-locations">Blocked pickup locations</label>
        <textarea id="admin-blocked-locations" data-admin-blocked>${escapeHtml(blocked.join('\n'))}</textarea>
      </div>
    </section>`;
}

function renderDashboard() {
  const payload = state.snapshot.payload;
  const normal = allRules(settings(), 'normal');
  const extra = allRules(settings(), 'extra');
  const goTo = Array.isArray(payload.goToGroups) ? payload.goToGroups.length : 0;
  const noGo = Array.isArray(payload.noGoGroups) ? payload.noGoGroups.length : 0;
  const quickAccessPages = [
    ['home', 'Home Page Settings', 'Ride Filters 1–3'],
    ['filters', 'Filters', 'Ride Filters 4–6 and DynamicFilterRules'],
    ['goto', 'GO TO Areas', `${goTo} groups saved`],
    ['nogo', 'NO GO Areas', `${noGo} groups saved`],
  ];
  if (isOwnerAdmin()) {
    quickAccessPages.push(['admin', 'Admin Settings', 'Pickup rejection settings']);
  }
  return `
    <section class="hero page-hero page-hero-dashboard">
      <div><div class="hero-kicker">Driver Preferences</div><h2>Good to see you, ${escapeHtml(state.user?.name || 'Ride Boss driver')}.</h2>
        <p>Manage your saved Ride Boss settings and keep them synchronized with your Android device using revision-aware saves.</p></div>
      <div class="hero-art" aria-hidden="true"><span>RB</span></div>
    </section>
    <section class="stat-grid">
      <article class="stat-card stat-card-revision"><span>Server revision</span><strong>${state.revision}</strong></article>
      <article class="stat-card stat-card-normal"><span>Android normal rules</span><strong>${normal.length}</strong></article>
      <article class="stat-card stat-card-extra"><span>Extra amount rules</span><strong>${extra.length}</strong></article>
      <article class="stat-card stat-card-areas"><span>GO TO / NO GO groups</span><strong>${goTo} / ${noGo}</strong></article>
    </section>
    <section class="panel settings-panel dashboard-quick-panel">
      <div class="panel-heading"><div><h2>Quick access</h2><p>Choose a settings area to review or update.</p></div></div>
      <div class="filter-grid">
        ${quickAccessPages.map(([page, title, detail]) =>
          `<article class="filter-card quick-link-card quick-link-card-${page}"><div class="filter-card-head"><h3>${title}</h3><span class="filter-tag">Settings</span></div><p class="subtle" style="margin:12px 0">${detail}</p><button class="button secondary small" type="button" data-page="${page}">Open section →</button></article>`).join('')}
      </div>
    </section>`;
}

function currentPageContent() {
  if (state.page === 'home') return renderHomePage();
  if (state.page === 'filters') return renderFiltersPage();
  if (state.page === 'goto') return renderAreasPage('goto');
  if (state.page === 'nogo') return renderAreasPage('nogo');
  if (state.page === 'admin') return isOwnerAdmin() ? renderAdminPage() : renderDashboard();
  return renderDashboard();
}

function render() {
  if (state.loading || !state.user || !state.snapshot) {
    renderLogin();
    return;
  }

  if (state.page === 'admin' && !isOwnerAdmin()) {
    state.page = 'dashboard';
    history.replaceState(null, '', '#dashboard');
  }

  const page = pages[state.page] || pages.dashboard;
  root.innerHTML = `
    <div class="portal-layout portal-shell">
      <aside class="sidebar app-sidebar" id="portal-sidebar">
        <div class="brand-row"><div class="brand-mark">RB</div><div class="brand-copy"><strong>Ride Boss</strong><span>Driver Portal</span></div></div>
        <div class="nav-label">WORKSPACE</div>
        <nav class="nav-list" aria-label="Portal sections">${pageNav()}</nav>
        <div class="sidebar-bottom">
          <div class="account-mini"><strong>${escapeHtml(state.user.name || 'Ride Boss account')}</strong><span>${escapeHtml(state.user.email || '')}</span></div>
          <button class="nav-button signout" type="button" data-action="logout">Sign out</button>
        </div>
      </aside>
      <main class="main-shell app-main">
        <header class="topbar portal-topbar">
          <div class="topbar-leading">
            <button class="button secondary mobile-menu" type="button" aria-label="Open navigation" data-action="menu">☰</button>
            <div class="page-heading"><h1>${page[0]}</h1><p>${escapeHtml(state.user.email || '')}</p></div>
          </div>
          <div class="top-actions">
            ${renderStatus()}
            <button class="button" type="button" data-action="save" ${state.saving || !state.dirty || state.conflict ? 'disabled' : ''}>${state.saving ? 'Saving…' : 'Save changes'}</button>
          </div>
        </header>
        <div class="page-content portal-page-content">
          ${renderConflict()}
          ${state.error && !state.conflict ? `<div class="notice error" role="alert" style="margin-bottom:18px">${escapeHtml(state.error)}</div>` : ''}
          ${currentPageContent()}
        </div>
      </main>
    </div>`;
  if (state.saving) {
    root.querySelectorAll('button, input, textarea, select').forEach((item) => {
      item.disabled = true;
    });
  }
}

function numericValue(input) {
  if (input.value.trim() === '') return null;
  const value = Number(input.value);
  if (!Number.isFinite(value) || value < 0) {
    throw new TypeError('Enter a valid non-negative number.');
  }
  return value;
}

function indexOfGroup(groups, id) {
  return Array.isArray(groups) ? groups.findIndex((group) => group.id === id) : -1;
}

function orderIds(payload, key, groups) {
  const existing = Array.isArray(payload[key]) ? payload[key] : [];
  const valid = existing.filter((id) => groups.some((group) => group.id === id));
  const seen = new Set(valid);
  return [...valid, ...groups.map((group) => group.id).filter((id) => !seen.has(id))];
}

function updateGroup(kind, id, key, value) {
  const goTo = kind === 'goto';
  const groupKey = goTo ? 'goToGroups' : 'noGoGroups';
  const groups = Array.isArray(state.snapshot.payload[groupKey])
    ? cloneJson(state.snapshot.payload[groupKey])
    : [];
  const index = indexOfGroup(groups, id);
  if (index < 0) return;
  groups[index] = { ...groups[index], [key]: value };
  markChanged(updatePayloadCollection(state.snapshot, groupKey, groups));
}

function addGroup(kind) {
  const goTo = kind === 'goto';
  const groupKey = goTo ? 'goToGroups' : 'noGoGroups';
  const orderKey = goTo ? 'goToOrder' : 'noGoOrder';
  const groups = Array.isArray(state.snapshot.payload[groupKey])
    ? cloneJson(state.snapshot.payload[groupKey])
    : [];
  const id = crypto.randomUUID();
  const createdAt = Date.now();
  const group = goTo
    ? {
        id, name: 'New GO TO group', isEnabled: true, areas: [],
        minPickupDistanceKm: 0, maxPickupDistanceKm: null,
        minDropDistanceKm: 0, maxDropDistanceKm: null,
        minFareRupees: null, maxFareRupees: null,
        overrideMaxPickupDistance: false, overrideMaxDropDistance: false,
        overrideMinFare: false, overrideMaxFare: false, createdAt,
      }
    : { id, name: 'New NO GO group', isEnabled: true, areas: [], preferredAction: 'REJECT', createdAt };
  groups.push(group);
  let snapshot = updatePayloadCollection(state.snapshot, groupKey, groups);
  const order = orderIds(snapshot.payload, orderKey, groups);
  snapshot = updatePayloadCollection(snapshot, orderKey, order);
  markChanged(snapshot);
}

function reorderGroup(kind, id, direction) {
  const goTo = kind === 'goto';
  const groupKey = goTo ? 'goToGroups' : 'noGoGroups';
  const orderKey = goTo ? 'goToOrder' : 'noGoOrder';
  const groups = orderedGroups(state.snapshot.payload[groupKey], state.snapshot.payload[orderKey]);
  const index = groups.findIndex((group) => group.id === id);
  const target = index + direction;
  if (index < 0 || target < 0 || target >= groups.length) return;
  [groups[index], groups[target]] = [groups[target], groups[index]];
  let snapshot = updatePayloadCollection(state.snapshot, groupKey, groups);
  snapshot = updatePayloadCollection(snapshot, orderKey, groups.map((group) => group.id));
  markChanged(snapshot);
}

function removeGroup(kind, id) {
  if (!window.confirm('Delete this area group from the website snapshot?')) return;
  const goTo = kind === 'goto';
  const groupKey = goTo ? 'goToGroups' : 'noGoGroups';
  const orderKey = goTo ? 'goToOrder' : 'noGoOrder';
  const groups = (state.snapshot.payload[groupKey] || []).filter((group) => group.id !== id);
  const order = (state.snapshot.payload[orderKey] || []).filter((groupId) => groupId !== id);
  let snapshot = updatePayloadCollection(state.snapshot, groupKey, groups);
  snapshot = updatePayloadCollection(snapshot, orderKey, order);
  markChanged(snapshot);
}

function validateSnapshot() {
  const payload = state.snapshot?.payload;
  if (!payload || !payload.settings || typeof payload.settings !== 'object') {
    return 'The saved settings snapshot is invalid. Reload before editing.';
  }
  for (const key of ['goToGroups', 'noGoGroups', 'goToOrder', 'noGoOrder']) {
    if (payload[key] !== undefined && !Array.isArray(payload[key])) {
      return `The saved ${key} value is not a list. No data was changed.`;
    }
  }
  return validateChangedRules(state.acknowledgedSnapshot, state.snapshot);
}

async function saveChanges(expectedRevision = state.revision) {
  if (state.saving || !state.dirty) return;
  const validation = validateSnapshot();
  if (validation) {
    state.error = validation;
    state.status = 'error';
    state.statusMessage = 'Check filter values';
    render();
    return;
  }
  const pendingSnapshot = cloneJson(state.snapshot);
  state.saving = true;
  state.error = '';
  state.status = 'saving';
  state.statusMessage = 'Saving…';
  render();
  try {
    const result = await saveUserData(fetch, pendingSnapshot, expectedRevision);
    if (result.kind === 'conflict') {
      state.conflict = { snapshot: result.snapshot, revision: result.revision };
      state.status = 'conflict';
      state.statusMessage = 'Conflict needs your choice';
      state.error = '';
      return;
    }
    state.snapshot = result.snapshot || pendingSnapshot;
    state.acknowledgedSnapshot = cloneJson(state.snapshot);
    state.revision = result.revision;
    state.dirty = false;
    state.conflict = null;
    state.status = 'saved';
    state.statusMessage = 'Saved to server';
    state.error = '';
  } catch (error) {
    state.status = 'error';
    state.statusMessage = 'Offline or save failed';
    state.error = error instanceof Error ? error.message : 'Settings could not be saved.';
  } finally {
    state.saving = false;
    render();
  }
}

async function resolveWithServer() {
  if (!state.conflict) return;
  if (!window.confirm('Replace all pending website edits with the latest server snapshot?')) return;
  const conflict = state.conflict;
  state.snapshot = cloneJson(conflict.snapshot || emptySnapshot());
  state.acknowledgedSnapshot = cloneJson(state.snapshot);
  state.revision = conflict.revision;
  state.dirty = false;
  state.conflict = null;
  state.status = 'saved';
  state.statusMessage = 'Using latest server version';
  state.error = '';
  render();
}

async function resolveKeepWebsite() {
  if (!state.conflict) return;
  if (!window.confirm('Keep the complete website snapshot and retry it against the latest server revision?')) return;
  const latestRevision = state.conflict.revision;
  state.conflict = null;
  await saveChanges(latestRevision);
}

async function logout() {
  try {
    const response = await fetch('/api/v1/web/auth/logout', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: '{}',
    });
    const body = await response.json();
    if (!response.ok && response.status !== 401) {
      throw new Error(body.error?.message || 'Could not end the website session.');
    }
    state.user = null;
    state.authorization = null;
    state.snapshot = null;
    state.acknowledgedSnapshot = null;
    state.conflict = null;
    state.revision = 0;
    state.dirty = false;
    state.error = '';
    state.loading = false;
    render();
  } catch (error) {
    toast(error instanceof Error ? error.message : 'Sign out failed.', true);
  }
}

async function loadUserData() {
  state.status = 'loading';
  state.statusMessage = 'Loading saved settings…';
  render();
  const loaded = await fetchUserData(fetch);
  state.snapshot = loaded.snapshot;
  state.acknowledgedSnapshot = cloneJson(loaded.snapshot);
  state.revision = loaded.revision;
  state.dirty = false;
  state.conflict = null;
  state.status = 'saved';
  state.statusMessage = 'Synced with server';
}

async function checkSession() {
  const response = await fetch('/api/v1/web/auth/me', {
    method: 'GET',
    credentials: 'same-origin',
    cache: 'no-store',
  });
  if (response.status === 401 || response.status === 403) return null;
  const body = await response.json();
  if (!response.ok || body.success !== true || !body.data?.authorization?.authorized) {
    throw new Error(body.error?.message || 'Website authorization could not be verified.');
  }
  return {
    user: body.data.user,
    authorization: body.data.authorization,
  };
}

function loadGoogleIdentity() {
  if (!state.googleClientId) return;
  const initialize = () => {
    if (!window.google?.accounts?.id) {
      state.error = 'Google sign-in could not be loaded. Check your connection and retry.';
      renderLogin();
      return;
    }
    window.google.accounts.id.initialize({
      client_id: state.googleClientId,
      callback: async ({ credential }) => {
        if (!credential) {
          state.error = 'Google did not return a sign-in credential.';
          renderLogin();
          return;
        }
        try {
          const response = await fetch('/api/v1/web/auth/google', {
            method: 'POST',
            credentials: 'same-origin',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ idToken: credential }),
          });
          const body = await response.json();
          if (!response.ok || body.success !== true) {
            throw new Error(body.error?.message || 'Website sign-in was not authorized.');
          }
          state.user = body.data.user;
          state.authorization = body.data.authorization;
          if (!state.authorization?.authorized) {
            throw new Error('Website authorization could not be verified.');
          }
          state.loading = true;
          state.error = '';
          await loadUserData();
          state.loading = false;
          render();
        } catch (error) {
          state.error = error instanceof Error ? error.message : 'Website sign-in failed.';
          state.loading = false;
          renderLogin();
        }
      },
    });
    const button = document.getElementById('google-button');
    if (button) {
      window.google.accounts.id.renderButton(button, {
        theme: 'outline',
        size: 'large',
        shape: 'pill',
        text: 'continue_with',
        width: Math.min(330, Math.max(220, button.clientWidth)),
      });
    }
  };
  if (window.google?.accounts?.id) {
    initialize();
    return;
  }
  const script = document.createElement('script');
  script.src = 'https://accounts.google.com/gsi/client';
  script.async = true;
  script.defer = true;
  script.onload = initialize;
  script.onerror = () => {
    state.error = 'Google sign-in could not be loaded. Check your connection and retry.';
    renderLogin();
  };
  document.head.append(script);
}

async function startPortal() {
  state.loading = true;
  render();
  try {
    const configResponse = await fetch('/api/v1/web/auth/config', { cache: 'no-store' });
    const configBody = await configResponse.json();
    if (configResponse.ok && configBody.success === true) {
      state.googleClientId = String(configBody.data?.googleClientId || '');
    }
  } catch {
    state.googleClientId = '';
  }
  try {
    const session = await checkSession();
    if (session) {
      state.user = session.user;
      state.authorization = session.authorization;
      if (!state.authorization?.authorized) {
        throw new Error('Website authorization could not be verified.');
      }
      await loadUserData();
      state.loading = false;
      render();
      return;
    }
  } catch (error) {
    state.error = error instanceof Error ? error.message : 'Website session could not be verified.';
  }
  state.loading = false;
  renderLogin();
  loadGoogleIdentity();
}

function updateGroupFromInput(input) {
  const field = input.dataset.groupField;
  let value = input.type === 'checkbox' ? input.checked : input.value;
  if (field === 'areas') {
    value = parseAreaList(input.value);
  }
  updateGroup(input.dataset.groupKind, input.dataset.groupId, field, value);
}

root.addEventListener('change', (event) => {
  const input = event.target;
  if (!(input instanceof HTMLInputElement || input instanceof HTMLTextAreaElement || input instanceof HTMLSelectElement)) return;
  try {
    if (input.dataset.standardToggle) {
      const filterNumber = Number(input.dataset.standardToggle);
      const filter = STANDARD_FILTERS.find((item) => item.number === filterNumber);
      if (filter) markChanged(updateStandardFilter(state.snapshot, filterNumber, { enabled: input.checked }));
      return;
    }
    if (input.dataset.standardNumber) {
      const filterNumber = Number(input.dataset.standardNumber);
      const filter = STANDARD_FILTERS.find((item) => item.number === filterNumber);
      const numericField = input.dataset.standardField;
      const field = numericField === filter?.minimum
        ? 'minimumRupees'
        : numericField === filter?.pickup ? 'maxPickupKm' : 'maxDropKm';
      markChanged(updateStandardFilter(state.snapshot, filterNumber, { [field]: numericValue(input) }));
      return;
    }
    if (input.dataset.ruleCollection && input.dataset.ruleKey) {
      const value = input.type === 'checkbox' ? input.checked : numericValue(input);
      markChanged(updateDynamicRule(
        state.snapshot,
        input.dataset.ruleCollection,
        input.dataset.ruleId,
        input.dataset.ruleKey,
        value
      ));
      return;
    }
    if (input.dataset.settingToggle) {
      updateField(input.dataset.settingToggle, input.checked);
      return;
    }
    if (input.dataset.adminBlocked !== undefined) {
      const locations = input.value.split(/\r?\n/).map((item) => item.trim()).filter(Boolean);
      updateField('adminPickupBlockedLocations', locations);
      return;
    }
    if (input.dataset.groupKind && input.dataset.groupField) {
      updateGroupFromInput(input);
    }
  } catch (error) {
    toast(error instanceof Error ? error.message : 'That change could not be applied.', true);
    render();
  }
});

root.addEventListener('click', async (event) => {
  const target = event.target instanceof Element ? event.target.closest('button') : null;
  if (!target || target.disabled) return;
  const page = target.dataset.page;
  if (page && pages[page]) {
    navigateTo(page);
    return;
  }

  const action = target.dataset.action;
  if (action === 'menu') {
    root.querySelector('#portal-sidebar')?.classList.toggle('open');
  } else if (action === 'save') {
    await saveChanges();
  } else if (action === 'logout') {
    await logout();
  } else if (action === 'use-server') {
    await resolveWithServer();
  } else if (action === 'keep-website') {
    await resolveKeepWebsite();
  } else if (action === 'rule-add') {
    const result = addDynamicRule(state.snapshot, target.dataset.kind, crypto.randomUUID());
    if (!result.added) {
      toast(`Maximum ${MAX_DYNAMIC_RULES} Android rules reached. Remove an entry before adding another.`, true);
      return;
    }
    markChanged(result.snapshot);
  } else if (action === 'rule-delete') {
    if (!window.confirm('Delete this DynamicFilterRule?')) return;
    markChanged(deleteDynamicRule(state.snapshot, target.dataset.kind, target.dataset.ruleId));
  } else if (action === 'rule-move') {
    markChanged(moveDynamicRule(
      state.snapshot,
      target.dataset.kind,
      target.dataset.ruleId,
      Number(target.dataset.direction)
    ));
  } else if (action === 'group-add') {
    addGroup(target.dataset.kind);
  } else if (action === 'group-delete') {
    removeGroup(target.dataset.kind, target.dataset.groupId);
  } else if (action === 'group-move') {
    reorderGroup(target.dataset.kind, target.dataset.groupId, Number(target.dataset.direction));
  }
});

window.addEventListener('hashchange', () => {
  const page = location.hash.slice(1);
  if (page in pages && page !== state.page) {
    navigateTo(page, false);
  }
});

startPortal();
