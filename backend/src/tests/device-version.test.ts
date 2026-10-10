import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  classifyCustomerVersion,
  validateDeviceVersionReport,
} from '../modules/device/device-version.js';

describe('Stage A Device version telemetry validation', () => {
  it('accepts an actual Android version code/name pair', () => {
    assert.deepEqual(validateDeviceVersionReport({ versionCode: 2, versionName: '1.1' }),
      { versionCode: 2, versionName: '1.1' });
  });

  it('rejects absent, malformed, negative, floating or fabricated version metadata', () => {
    for (const body of [null, {}, { versionCode: 0, versionName: '1.0' },
      { versionCode: -1, versionName: '1.0' },
      { versionCode: 1.5, versionName: '1.0' },
      { versionCode: '2', versionName: '1.1' },
      { versionCode: 2, versionName: '' },
      { versionCode: 2, versionName: 'bad version' }]) {
      assert.throws(() => validateDeviceVersionReport(body));
    }
  });

  it('classifies only known, valid reports relative to published version', () => {
    assert.equal(classifyCustomerVersion(2, 2), 'LATEST');
    assert.equal(classifyCustomerVersion(1, 2), 'UPDATE_NEEDED');
    assert.equal(classifyCustomerVersion(3, 2), 'UNRECOGNIZED');
    assert.equal(classifyCustomerVersion(null, 2), 'UNKNOWN_LEGACY');
    assert.equal(classifyCustomerVersion(2, null), 'UNKNOWN_LEGACY');
    assert.equal(classifyCustomerVersion(0, 2), 'UNKNOWN_LEGACY');
  });
});
