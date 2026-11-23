import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { decideInitialAdminSeed } from '../utils/initial-admin-seed.js';

describe('Initial Admin seed credential and role preservation', () => {
  it('does not reset or promote an existing configured Admin', () => {
    assert.deepEqual(decideInitialAdminSeed(true, false, undefined), { action: 'preserve-existing' });
  });

  it('refuses to create a new Admin when any other Admin identity already exists', () => {
    assert.throws(
      () => decideInitialAdminSeed(false, true, 'this-is-a-ci-only-long-password-12345'),
      /will not rename, reset, or promote an existing Admin/
    );
  });

  it('fails closed when first Admin creation has no explicit strong password', () => {
    assert.throws(() => decideInitialAdminSeed(false, false, undefined), /ADMIN_INITIAL_PASSWORD/);
    assert.throws(() => decideInitialAdminSeed(false, false, 'short-password'), /at least 20 characters/);
  });

  it('allows first-time creation only with an explicit password of sufficient length', () => {
    assert.deepEqual(
      decideInitialAdminSeed(false, false, 'this-is-a-ci-only-long-password-12345'),
      { action: 'create', password: 'this-is-a-ci-only-long-password-12345' }
    );
  });
});
