import assert from 'node:assert/strict';
import { beforeEach, describe, it } from 'node:test';
import type { PrismaClient } from '@prisma/client';
import { UserDataService } from '../modules/user-data/user-data.service.js';

type Backup = {
  id: string;
  userId: string;
  schemaVersion: number;
  payload: unknown;
  revision: number;
  versionedSyncEnabled: boolean;
  createdAt: Date;
  updatedAt: Date;
};

const records = new Map<string, Backup>();
let database: Pick<PrismaClient, 'userDataBackup'>;

function createDatabase(): Pick<PrismaClient, 'userDataBackup'> {
  const delegate = {
    findUnique: async ({ where }: any) => records.get(where.userId) ?? null,
    create: async ({ data }: any) => {
      if (records.has(data.userId)) throw { code: 'P2002' };
      const now = new Date();
      const backup: Backup = {
        id: `backup-${data.userId}`,
        revision: 1,
        versionedSyncEnabled: false,
        ...data,
        createdAt: now,
        updatedAt: now,
      };
      records.set(data.userId, backup);
      return backup;
    },
    updateMany: async ({ where, data }: any) => {
      const backup = records.get(where.userId);
      if (!backup ||
        (where.revision !== undefined && backup.revision !== where.revision) ||
        (where.versionedSyncEnabled !== undefined &&
          backup.versionedSyncEnabled !== where.versionedSyncEnabled)) {
        return { count: 0 };
      }
      backup.schemaVersion = data.schemaVersion;
      backup.payload = data.payload;
      backup.revision += data.revision.increment;
      if (data.versionedSyncEnabled !== undefined) {
        backup.versionedSyncEnabled = data.versionedSyncEnabled;
      }
      backup.updatedAt = new Date();
      return { count: 1 };
    },
  };
  return { userDataBackup: delegate } as unknown as Pick<PrismaClient, 'userDataBackup'>;
}

describe('user data revision protocol', () => {
  beforeEach(() => {
    records.clear();
    database = createDatabase();
  });

  it('creates revision one and increments revisions on accepted versioned writes', async () => {
    const created = await UserDataService.saveBackup(
      'u1', 1, { settings: { sound: true } }, 0, database
    );
    assert.equal(created.backup?.revision, 1);
    assert.equal(created.backup?.versionedSyncEnabled, true);
    const saved = await UserDataService.saveBackup(
      'u1', 1, { settings: { sound: false } }, 1, database
    );
    assert.equal(saved.backup?.revision, 2);
    assert.equal((saved.backup?.payload as any).settings.sound, false);
  });

  it('rejects stale revisions and preserves the latest payload', async () => {
    await UserDataService.saveBackup('u2', 1, { goToGroups: ['latest'] }, 0, database);
    const stale = await UserDataService.saveBackup('u2', 1, { goToGroups: ['stale'] }, 0, database);
    assert.equal(stale.conflict, true);
    assert.equal(stale.backup?.revision, 1);
    assert.deepEqual(stale.backup?.payload, { goToGroups: ['latest'] });
  });

  it('accepts legacy writes before versioned mode and advances their revision', async () => {
    await UserDataService.saveBackup('u3', 1, { settings: { one: 1 } }, undefined, database);
    const saved = await UserDataService.saveBackup('u3', 1, { settings: { one: 2 } }, undefined, database);
    assert.equal(saved.backup?.revision, 2);
    assert.equal(saved.backup?.versionedSyncEnabled, false);
  });

  it('rejects legacy writes after versioned mode is enabled', async () => {
    await UserDataService.saveBackup('u4', 1, {}, 0, database);
    const result = await UserDataService.saveBackup('u4', 1, { overwritten: true }, undefined, database);
    assert.equal(result.conflict, true);
    assert.equal(result.updateRequired, true);
    assert.equal(result.backup?.revision, 1);
  });

  it('allows only one simultaneous conditional write at a revision', async () => {
    await UserDataService.saveBackup('u5', 1, { initial: true }, 0, database);
    const results = await Promise.all([
      UserDataService.saveBackup('u5', 1, { writer: 'a' }, 1, database),
      UserDataService.saveBackup('u5', 1, { writer: 'b' }, 1, database),
    ]);
    assert.equal(results.filter((item) => !item.conflict).length, 1);
    assert.equal(records.get('u5')?.revision, 2);
  });

  it('handles simultaneous first versioned backup creation safely', async () => {
    const results = await Promise.all([
      UserDataService.saveBackup('u5-new', 1, { writer: 'a' }, 0, database),
      UserDataService.saveBackup('u5-new', 1, { writer: 'b' }, 0, database),
    ]);
    assert.equal(results.filter((item) => !item.conflict).length, 1);
    assert.equal(results.filter((item) => item.conflict).length, 1);
    assert.equal(records.get('u5-new')?.revision, 1);
  });

  it('prevents a legacy/versioned race from overwriting versioned data', async () => {
    await UserDataService.saveBackup('u6', 1, { initial: true }, undefined, database);
    const outcomes = await Promise.all([
      UserDataService.saveBackup('u6', 1, { writer: 'legacy' }, undefined, database),
      UserDataService.saveBackup('u6', 1, { writer: 'versioned' }, 1, database),
    ]);
    const stored = records.get('u6')!;
    if (stored.versionedSyncEnabled) {
      assert.equal((stored.payload as any).writer, 'versioned');
      assert.equal(outcomes[0].conflict, true);
    } else {
      assert.equal((stored.payload as any).writer, 'legacy');
      assert.equal(outcomes[1].conflict, true);
    }
  });

  it('isolates revisions and preserves complete additive payload fields per user', async () => {
    await UserDataService.saveBackup('u7', 1, {
      settings: {
        adminPickupRejectEnabled: true,
        adminPickupBlockedLocations: ['A'],
        additiveSetting: { retained: true },
      },
      goToGroups: [{ id: 'g1', additive: { retained: true } }],
      noGoGroups: [],
      goToOrder: ['g1'],
      noGoOrder: [],
      additiveTopLevel: { retained: true },
    }, undefined, database);
    await UserDataService.saveBackup('u8', 1, { own: true }, undefined, database);
    const result = await UserDataService.saveBackup('u7', 1, {
      settings: { adminPickupRejectEnabled: false, adminPickupBlockedLocations: [] },
      goToGroups: [{ id: 'g1', name: 'Updated name' }],
      noGoGroups: [],
      goToOrder: ['g1'],
      noGoOrder: [],
    }, undefined, database);
    const merged = result.backup?.payload as any;
    assert.equal(merged.settings.adminPickupRejectEnabled, false);
    assert.deepEqual(merged.settings.adminPickupBlockedLocations, []);
    assert.deepEqual(merged.settings.additiveSetting, { retained: true });
    assert.deepEqual(merged.additiveTopLevel, { retained: true });
    assert.deepEqual(merged.goToGroups[0].additive, { retained: true });
    assert.equal((await UserDataService.getBackup('u8', database))?.revision, 1);
  });
});
