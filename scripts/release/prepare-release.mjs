#!/usr/bin/env node
/**
 * Public RELEASE preparation only; NEVER run on commits/ordinary CI.
 * --approve-public-release plus --verified-max-code is required to write versions.
 * Historical customer APK audit must establish the maximum released code first.
 */
import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '../..');
const props = path.join(root, 'release-version.properties');
const ledger = path.join(root, 'releases/release-ledger.json');
const argv = process.argv.slice(2);
const has = name => argv.includes(name);
const arg = name => { const i = argv.indexOf(name); return i < 0 ? null : argv[i + 1]; };
const raw = fs.readFileSync(props, 'utf8');
const get = key => raw.match(new RegExp('^' + key + '=(.*)$', 'm'))?.[1];
const currentCode = Number(get('VERSION_CODE'));
const currentName = get('VERSION_NAME');
if (!Number.isSafeInteger(currentCode) || !/^\d+\.\d+$/.test(currentName || '')) {
  throw new Error('Invalid release-version.properties');
}
const history = JSON.parse(fs.readFileSync(ledger, 'utf8'));
if (!Array.isArray(history.reservedCodes) || !Array.isArray(history.publishedCodes)) {
  throw new Error('Invalid public release history');
}
if (has('--verify-only')) {
  if (!history.reservedCodes.includes(currentCode) && !history.publishedCodes.includes(currentCode)) {
    throw new Error('Current public versionCode is not recorded in release history');
  }
  console.log('Version metadata verified', currentName, currentCode);
  process.exit(0);
}
if (!has('--approve-public-release')) {
  throw new Error('Explicit --approve-public-release is required. No files changed.');
}
const historicalMax = Number(arg('--verified-max-code'));
if (!Number.isSafeInteger(historicalMax) || historicalMax < 1) {
  throw new Error('Provide --verified-max-code from the historical customer APK audit');
}
const nextCode = Math.max(currentCode, historicalMax, ...history.reservedCodes, ...history.publishedCodes) + 1;
const [major, minor] = currentName.split('.').map(Number);
const versionName = arg('--version-name') || `${major}.${minor + 1}`;
if (!/^\d+\.\d+$/.test(versionName) || (Number(versionName.split('.')[0]) !== major && !has('--approve-major'))) {
  throw new Error('Version name invalid or major release not explicitly approved');
}
const next = raw.replace(/^VERSION_CODE=.*$/m, `VERSION_CODE=${nextCode}`)
  .replace(/^VERSION_NAME=.*$/m, `VERSION_NAME=${versionName}`)
  .replace(/^RELEASE_DATE=.*$/m, `RELEASE_DATE=${new Date().toISOString().slice(0, 10)}`);
if (has('--dry-run')) {
  console.log({ nextCode, versionName, dryRun: true });
  process.exit(0);
}
history.reservedCodes.push(nextCode);
fs.writeFileSync(props, next);
fs.writeFileSync(ledger, JSON.stringify(history, null, 2) + '\n');
console.log('Release prepared; DO NOT publish without separate Super Admin authorization', nextCode, versionName);
