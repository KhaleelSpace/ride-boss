#!/usr/bin/env node
/** Offline CI artifact integrity checker (Android build-tools apksigner and aapt required). */
import { execFileSync } from 'node:child_process';
import { readFileSync, existsSync } from 'node:fs';
import { resolve } from 'node:path';
import { createHash, createHmac } from 'node:crypto';
const root = resolve(import.meta.dirname, '../..');
const props = readFileSync(resolve(root, 'release-version.properties'), 'utf8');
const get = key => props.match(new RegExp('^' + key + '=(.*)$', 'm'))?.[1];
const file = process.argv[2];
const expectedCert = (process.env.RIDE_BOSS_RELEASE_CERT_SHA256 || '').replace(/:/g, '').toLowerCase();
if (!file || !existsSync(file) || !expectedCert) throw new Error('APK file and approved release certificate fingerprint are required');
const apk = resolve(file);
const output = execFileSync('aapt', ['dump', 'badging', apk], { encoding: 'utf8' });
const pack = output.match(/package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'/);
if (!pack || pack[1] !== 'com.aistudio.rideboss.rkpvw' ||
    pack[2] !== get('VERSION_CODE') || pack[3] !== get('VERSION_NAME')) {
  throw new Error('APK package / version differs from approved release properties');
}
const signing = execFileSync('apksigner', ['verify', '--print-certs', apk], { encoding: 'utf8' });
const cert = signing.match(/Signer #1 certificate SHA-256 digest: ([a-f0-9:]+)/i)?.[1]?.replace(/:/g,'').toLowerCase();
if (cert !== expectedCert) throw new Error('Release APK signing certificate mismatch');
const bytes = readFileSync(apk);
const manifest = {
  versionCode: Number(pack[2]), versionName: pack[3],
  packageId: pack[1], apkSha256: createHash('sha256').update(bytes).digest('hex'),
  apkBytes: bytes.length, signingSha256: cert,
};
const proofKey = process.env.APK_RELEASE_MANIFEST_KEY || '';
if (proofKey.length < 32) throw new Error('Trusted CI release manifest key must be configured');
const proof = [manifest.versionCode, manifest.versionName, manifest.apkSha256,
  manifest.apkBytes, manifest.signingSha256].join(':');
manifest.verificationProof = createHmac('sha256', proofKey).update(proof).digest('hex');
console.log(JSON.stringify(manifest, null, 2));
