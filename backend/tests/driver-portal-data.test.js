import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  MAX_DYNAMIC_RULES,
  STANDARD_FILTERS,
  addDynamicRule,
  additionalRules,
  allRules,
  deleteDynamicRule,
  emptySnapshot,
  formatAreaList,
  parseAreaList,
  legacyNormalRules,
  moveDynamicRule,
  normalizeNoGoPreferredAction,
  saveUserData,
  updateDynamicRule,
  updatePayloadCollection,
  updateSetting,
  updateStandardFilter,
  validateChangedRules,
  withActivePage,
} from '../public/driver-portal-data.js';

function rule(id, enabled = false) {
  return {
    id,
    enabled,
    minimumRupees: 80,
    maxPickupKm: 0.7,
    maxDropKm: 6,
    futureRuleProperty: { retained: true },
  };
}

function fullSnapshot() {
  const snapshot = emptySnapshot();
  snapshot.payload.settings = {
    additionalNormalFilters: [2, 3, 4, 5, 6].map((number) => rule(`rule-${number}`)),
    extraAmountFilters: [rule('extra-1')],
    adminPickupRejectEnabled: true,
    adminPickupBlockedLocations: ['Depot A'],
    futureSetting: { keep: 'this' },
  };
  snapshot.payload.goToGroups = [{ id: 'go-1', name: 'Airport', futureGroupField: ['keep'] }];
  snapshot.payload.noGoGroups = [{ id: 'no-1', name: 'Market', futureGroupField: { keep: true } }];
  snapshot.payload.goToOrder = ['go-1'];
  snapshot.payload.noGoOrder = ['no-1'];
  snapshot.futurePayloadProperty = { preserved: true };
  return snapshot;
}

describe('Driver Portal area list parsing and formatting', () => {
  const example = ['Karwan', 'Asif Nagar'];

  it('splits comma-separated entries', () => {
    assert.deepEqual(parseAreaList('Karwan, Asif Nagar'), example);
  });

  it('splits LF line breaks', () => {
    assert.deepEqual(parseAreaList('Karwan\nAsif Nagar'), example);
  });

  it('splits CRLF line breaks', () => {
    assert.deepEqual(parseAreaList('Karwan\r\nAsif Nagar'), example);
  });

  it('splits semicolon separators', () => {
    assert.deepEqual(parseAreaList('Karwan; Asif Nagar'), example);
  });

  it('splits pipe separators', () => {
    assert.deepEqual(parseAreaList('Karwan | Asif Nagar'), example);
  });

  it('splits bullet separators and accepts bullet-prefixed list items', () => {
    assert.deepEqual(parseAreaList('Karwan • Asif Nagar'), example);
    assert.deepEqual(parseAreaList('• Karwan\n• Asif Nagar'), example);
    assert.deepEqual(parseAreaList('- Karwan\n- Asif Nagar'), example);
  });

  it('splits spaced dashes but retains unspaced hyphens in area names', () => {
    assert.deepEqual(parseAreaList('Karwan - Asif Nagar'), example);
    assert.deepEqual(
      parseAreaList('Banjara Hills, Hyderabad-Secunderabad, Gachibowli-Miyapur'),
      ['Banjara Hills', 'Hyderabad-Secunderabad', 'Gachibowli-Miyapur'],
    );
  });

  it('supports mixed separators and preserves the original order', () => {
    assert.deepEqual(
      parseAreaList('Karwan, Asif Nagar\r\nJhirra; Tappachabutra | Banjara Hills • Tolichowki - Mehdipatnam'),
      ['Karwan', 'Asif Nagar', 'Jhirra', 'Tappachabutra', 'Banjara Hills', 'Tolichowki', 'Mehdipatnam'],
    );
  });

  it('removes empty tokens without deduplicating valid entries', () => {
    assert.deepEqual(parseAreaList('Karwan,, ; | •\n\nAsif Nagar - - Jhirra,,'), [
      'Karwan', 'Asif Nagar', 'Jhirra',
    ]);
    assert.deepEqual(parseAreaList('Karwan, Asif Nagar, Karwan'), [
      'Karwan', 'Asif Nagar', 'Karwan',
    ]);
  });

  it('formats legacy comma-packed GO TO and NO GO arrays for display without mutating saved data', () => {
    const snapshot = emptySnapshot();
    snapshot.payload.goToGroups = [
      { id: 'go-1', name: 'Old City', areas: ['Karwan, Asif Nagar', 'Jhirra'], custom: { keep: true } },
      { id: 'go-2', name: 'New City', areas: ['Banjara Hills'] },
    ];
    snapshot.payload.noGoGroups = [
      { id: 'no-1', name: 'Excluded', areas: ['Tappachabutra, Tolichowki'], custom: ['preserve'] },
    ];
    snapshot.payload.goToOrder = ['go-2', 'go-1'];
    snapshot.payload.noGoOrder = ['no-1'];
    const original = structuredClone(snapshot);

    assert.equal(formatAreaList(snapshot.payload.goToGroups[0].areas), 'Karwan\nAsif Nagar\nJhirra');
    assert.equal(formatAreaList(snapshot.payload.noGoGroups[0].areas), 'Tappachabutra\nTolichowki');
    assert.deepEqual(snapshot, original);
    assert.deepEqual(snapshot.payload.goToGroups.map((group) => group.id), ['go-1', 'go-2']);
    assert.deepEqual(snapshot.payload.goToOrder, ['go-2', 'go-1']);
    assert.deepEqual(snapshot.payload.goToGroups[0].custom, { keep: true });
    assert.deepEqual(snapshot.payload.noGoGroups[0].custom, ['preserve']);
  });
});

describe('Driver Portal NO GO action compatibility', () => {
  it('exposes only Reject and Skip by normalizing legacy Ignore to Skip', () => {
    assert.equal(normalizeNoGoPreferredAction('REJECT'), 'REJECT');
    assert.equal(normalizeNoGoPreferredAction('SKIP'), 'SKIP');
    assert.equal(normalizeNoGoPreferredAction('IGNORE'), 'SKIP');
    assert.equal(normalizeNoGoPreferredAction(undefined), 'SKIP');
  });
});

describe('Driver Portal snapshot editing', () => {
  it('maps all six independent standard filters to their Android fields', () => {
    assert.deepEqual(
      STANDARD_FILTERS.map((filter) => [filter.enabled, filter.minimum, filter.pickup, filter.drop]),
      [
        ['mainFilterEnabled', 'minFareRupees', 'maxPickupDistanceKm', 'maxDropDistanceKm'],
        ['filter2Enabled', 'filter2MinFareRupees', 'filter2MaxPickupDistanceKm', 'filter2MaxDropDistanceKm'],
        ['filter3Enabled', 'filter3MinFareRupees', 'filter3MaxPickupDistanceKm', 'filter3MaxDropDistanceKm'],
        ['filter4Enabled', 'filter4MinFareRupees', 'filter4MaxPickupDistanceKm', 'filter4MaxDropDistanceKm'],
        ['filter5Enabled', 'filter5MinFareRupees', 'filter5MaxPickupDistanceKm', 'filter5MaxDropDistanceKm'],
        ['filter6Enabled', 'filter6MinFareRupees', 'filter6MaxPickupDistanceKm', 'filter6MaxDropDistanceKm'],
      ]
    );

    let snapshot = fullSnapshot();
    for (const filter of STANDARD_FILTERS) {
      snapshot = updateStandardFilter(snapshot, filter.number, {
        enabled: filter.number % 2 === 0,
        minimumRupees: 100 + filter.number,
        maxPickupKm: 1 + filter.number / 10,
        maxDropKm: 7 + filter.number,
      });
      assert.equal(snapshot.payload.settings[filter.enabled], filter.number % 2 === 0);
      assert.equal(snapshot.payload.settings[filter.minimum], 100 + filter.number);
      assert.equal(snapshot.payload.settings[filter.pickup], 1 + filter.number / 10);
      assert.equal(snapshot.payload.settings[filter.drop], 7 + filter.number);
      if (filter.number > 1) {
        const dynamic = snapshot.payload.settings.additionalNormalFilters[filter.number - 2];
        assert.equal(dynamic.enabled, filter.number % 2 === 0);
        assert.equal(dynamic.minimumRupees, 100 + filter.number);
        assert.deepEqual(dynamic.futureRuleProperty, { retained: true });
      }
    }
    assert.equal(snapshot.payload.settings.additionalNormalFilters[0].id, 'rule-2');
  });

  it('keeps Filter 1 edits independent and preserves unrelated snapshot data', () => {
    const original = fullSnapshot();
    const changed = updateStandardFilter(original, 1, {
      enabled: false,
      minimumRupees: 125,
    });
    assert.equal(changed.payload.settings.mainFilterEnabled, false);
    assert.equal(changed.payload.settings.minFareRupees, 125);
    assert.equal(changed.payload.settings.maxFareRupees, undefined);
    assert.deepEqual(changed.payload.settings.additionalNormalFilters, original.payload.settings.additionalNormalFilters);
    assert.deepEqual(changed.payload.goToGroups, original.payload.goToGroups);
    assert.deepEqual(changed.payload.noGoGroups, original.payload.noGoGroups);
    assert.deepEqual(changed.payload.goToOrder, original.payload.goToOrder);
    assert.deepEqual(changed.payload.noGoOrder, original.payload.noGoOrder);
    assert.deepEqual(changed.payload.settings.adminPickupBlockedLocations, ['Depot A']);
    assert.deepEqual(changed.futurePayloadProperty, { preserved: true });
  });

  it('materializes a short legacy dynamic list without losing standard filter state', () => {
    const snapshot = emptySnapshot();
    snapshot.payload.settings = {
      additionalNormalFilters: [rule('existing-filter-2')],
      filter3Enabled: true,
      filter3MinFareRupees: 140,
    };
    const changed = updateStandardFilter(snapshot, 3, {
      enabled: false,
      minimumRupees: 150,
    });
    const rules = changed.payload.settings.additionalNormalFilters;
    assert.equal(rules.length, 5);
    assert.equal(rules[0].id, 'existing-filter-2');
    assert.deepEqual(rules[0].futureRuleProperty, { retained: true });
    assert.equal(rules[1].enabled, false);
    assert.equal(rules[1].minimumRupees, 150);
    assert.equal(rules[1].id, 'legacy-filter-3');
  });

  it('supports 20 total normal rules, retaining the five standard entries', () => {
    let snapshot = emptySnapshot();
    snapshot.payload.settings.additionalNormalFilters = legacyNormalRules();
    for (let index = 0; index < 15; index += 1) {
      const result = addDynamicRule(snapshot, 'normal', `normal-${index}`);
      assert.equal(result.added, true);
      snapshot = result.snapshot;
    }
    assert.equal(allRules(snapshot.payload.settings, 'normal').length, MAX_DYNAMIC_RULES);
    assert.equal(additionalRules(snapshot.payload.settings, 'normal').length, 15);
    const overflow = addDynamicRule(snapshot, 'normal', 'normal-overflow');
    assert.equal(overflow.added, false);
    assert.equal(allRules(overflow.snapshot.payload.settings, 'normal').length, 20);
  });

  it('supports 20 extra amount rules and never truncates an oversized existing list', () => {
    let snapshot = emptySnapshot();
    snapshot.payload.settings.extraAmountFilters = [];
    for (let index = 0; index < MAX_DYNAMIC_RULES; index += 1) {
      const result = addDynamicRule(snapshot, 'extra', `extra-${index}`);
      assert.equal(result.added, true);
      snapshot = result.snapshot;
    }
    assert.equal(allRules(snapshot.payload.settings, 'extra').length, 20);
    assert.equal(addDynamicRule(snapshot, 'extra', 'extra-overflow').added, false);
    snapshot.payload.settings.extraAmountFilters.push(rule('legacy-overflow'));
    assert.equal(allRules(snapshot.payload.settings, 'extra').length, 21);
    assert.equal(addDynamicRule(snapshot, 'extra', 'still-no-add').added, false);
    assert.equal(allRules(snapshot.payload.settings, 'extra').length, 21);
  });

  it('edits, enables, reorders and deletes full DynamicFilterRule objects', () => {
    const snapshot = emptySnapshot();
    snapshot.payload.settings.additionalNormalFilters = [
      ...legacyNormalRules(),
      rule('custom-a'),
      rule('custom-b'),
    ];
    let changed = updateDynamicRule(snapshot, 'normal', 'custom-a', 'minimumRupees', 155);
    changed = updateDynamicRule(changed, 'normal', 'custom-a', 'enabled', true);
    let custom = additionalRules(changed.payload.settings, 'normal');
    assert.equal(custom[0].minimumRupees, 155);
    assert.equal(custom[0].enabled, true);
    assert.deepEqual(custom[0].futureRuleProperty, { retained: true });

    changed = moveDynamicRule(changed, 'normal', 'custom-b', -1);
    custom = additionalRules(changed.payload.settings, 'normal');
    assert.deepEqual(custom.map((item) => item.id), ['custom-b', 'custom-a']);
    changed = deleteDynamicRule(changed, 'normal', 'custom-b');
    custom = additionalRules(changed.payload.settings, 'normal');
    assert.deepEqual(custom.map((item) => item.id), ['custom-a']);
    assert.equal(changed.payload.settings.additionalNormalFilters.length, 6);
  });

  it('preserves edits across sections and keeps complete area and Admin settings', () => {
    let snapshot = fullSnapshot();
    snapshot = updateStandardFilter(snapshot, 1, { minimumRupees: 120 });
    snapshot = updatePayloadCollection(snapshot, 'goToGroups', [
      { ...snapshot.payload.goToGroups[0], name: 'Airport Route' },
    ]);
    snapshot = updateSetting(snapshot, 'adminPickupRejectEnabled', false);
    snapshot = updateSetting(snapshot, 'adminPickupBlockedLocations', ['Depot B']);
    assert.equal(snapshot.payload.settings.minFareRupees, 120);
    assert.equal(snapshot.payload.goToGroups[0].name, 'Airport Route');
    assert.deepEqual(snapshot.payload.goToGroups[0].futureGroupField, ['keep']);
    assert.deepEqual(snapshot.payload.noGoGroups, fullSnapshot().payload.noGoGroups);
    assert.equal(snapshot.payload.settings.adminPickupRejectEnabled, false);
    assert.deepEqual(snapshot.payload.settings.adminPickupBlockedLocations, ['Depot B']);
    assert.deepEqual(snapshot.payload.settings.futureSetting, { keep: 'this' });
  });

  it('switches sections without replacing the unsaved website snapshot', () => {
    let draft = {
      page: 'home',
      snapshot: updateStandardFilter(fullSnapshot(), 1, { minimumRupees: 125 }),
      dirty: true,
      revision: 6,
    };
    const pending = draft.snapshot;
    draft = withActivePage(draft, 'filters');
    draft = withActivePage(draft, 'goto');
    assert.equal(draft.page, 'goto');
    assert.equal(draft.dirty, true);
    assert.equal(draft.revision, 6);
    assert.equal(draft.snapshot.payload.settings.minFareRupees, 125);
    assert.equal(draft.snapshot, pending);
  });

  it('validates changed rules but permits untouched existing DynamicFilterRule values', () => {
    const original = emptySnapshot();
    original.payload.settings.extraAmountFilters = [rule('saved')];
    const unchanged = structuredClone(original);
    unchanged.payload.settings.extraAmountFilters[0].futureRuleProperty.retained = false;
    assert.equal(validateChangedRules(original, unchanged), null);

    const added = addDynamicRule(original, 'extra', 'new-rule').snapshot;
    assert.match(validateChangedRules(original, added), /at least one value/);
    const completed = updateDynamicRule(added, 'extra', 'new-rule', 'minimumRupees', 90);
    assert.equal(validateChangedRules(original, completed), null);
  });

  it('saves the full snapshot with the expected revision and exposes 409 without merging', async () => {
    const snapshot = fullSnapshot();
    let requestOptions;
    const success = await saveUserData(async (_url, options) => {
      requestOptions = options;
      return {
        status: 200,
        ok: true,
        json: async () => ({ success: true, revision: 8, data: { ...snapshot, revision: 8 } }),
      };
    }, snapshot, 7);
    assert.equal(requestOptions.method, 'PUT');
    assert.equal(requestOptions.credentials, 'same-origin');
    assert.equal(JSON.parse(requestOptions.body).expectedRevision, 7);
    assert.deepEqual(JSON.parse(requestOptions.body).payload, snapshot.payload);
    assert.equal(success.kind, 'saved');
    assert.equal(success.revision, 8);

    const remote = { schemaVersion: 1, revision: 9, payload: { settings: { remote: true } } };
    const conflict = await saveUserData(async () => ({
      status: 409,
      ok: false,
      json: async () => ({ success: false, revision: 9, data: remote }),
    }), snapshot, 8);
    assert.equal(conflict.kind, 'conflict');
    assert.deepEqual(conflict.snapshot, remote);
    assert.equal(conflict.revision, 9);
    assert.equal(snapshot.payload.settings.futureSetting.keep, 'this');
  });
});
