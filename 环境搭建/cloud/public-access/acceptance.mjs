import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../..');
const runtime = path.join(root, 'frontend/.design/cloud-deployment/public-access');
const read = async name => JSON.parse(await fs.readFile(path.join(runtime, name), 'utf8'));
const results = [];
const reportPath = path.join(runtime, 'public-machine-acceptance.json');
const serviceToken = await read('service-token.json');
const originSecret = await read('origin-secrets.json');
const organization = await read('organization.json');
const completed = await read('completed-vercel-deployment.json');
const request = (url, options = {}) => fetch(url, { ...options, redirect: 'manual', signal: AbortSignal.timeout(30000) });
async function check(name, action) {
  try {
    const evidence = await action();
    results.push({ name, pass: true, ...evidence });
    console.log(`${name}: PASS`);
  } catch (error) {
    results.push({ name, pass: false, error: error instanceof assert.AssertionError ? 'Unexpected response' : error.message });
    await fs.writeFile(reportPath, JSON.stringify({ at: new Date().toISOString(), results, ownerBrowserAcceptance: 'pending' }, null, 2));
    throw new Error(`${name}: failed; inspect private acceptance report`);
  }
}
for (const pathname of ['/', '/backend/api/user/auth/me']) {
  await check(`access-reject-${pathname}`, async () => {
    const response = await request(`https://listen.takagihub.online${pathname}`);
    assert.ok([302, 303].includes(response.status));
    assert.equal(new URL(response.headers.get('location')).hostname, organization.auth_domain);
    return { status: response.status, result: 'Access login required' };
  });
}
await check('origin-reject-unauthenticated', async () => {
  const response = await request('https://listen-api.takagihub.online/api/album/category/getBaseCategoryList');
  assert.ok([401, 403].includes(response.status));
  return { status: response.status };
});
for (const hostname of ['bookworm-in-love-web.vercel.app', completed.url]) {
  await check(`vercel-reject-${hostname}`, async () => {
    const response = await request(`https://${hostname}/`, { headers: { 'X-Bookworm-Origin-Key': 'invalid-probe' } });
    assert.equal(response.status, 403);
    return { status: response.status };
  });
}
const sourceHeaders = { 'CF-Access-Client-Id': serviceToken.client_id, 'CF-Access-Client-Secret': serviceToken.client_secret };
await check('origin-internal-path-rejection', async () => {
  const response = await request('https://listen-api.takagihub.online/api/actuator', { headers: sourceHeaders });
  assert.equal(response.status, 404);
  return { status: response.status };
});
await check('trusted-vercel-build', async () => {
  const headers = { 'X-Bookworm-Origin-Key': originSecret.vercelOriginKey };
  const html = await request('https://bookworm-in-love-web.vercel.app/', { headers });
  assert.equal(html.status, 200);
  const content = await html.text();
  const assets = [...new Set(content.match(/\/assets\/[^"'\s<>]+\.(?:js|css)/g) || [])];
  assert.ok(assets.some(asset => asset.endsWith('.js')) && assets.some(asset => asset.endsWith('.css')));
  const hashes = [];
  for (const asset of assets) {
    const response = await request(`https://bookworm-in-love-web.vercel.app${asset}`, { headers });
    assert.equal(response.status, 200);
    const bytes = Buffer.from(await response.arrayBuffer());
    const local = await fs.readFile(path.join(root, 'frontend/dist', asset.slice(1)));
    assert.equal(createHash('sha256').update(bytes).digest('hex'), createHash('sha256').update(local).digest('hex'));
    for (const secret of [serviceToken.client_secret, originSecret.vercelOriginKey]) assert.equal(bytes.includes(Buffer.from(secret)), false);
    hashes.push({ asset, sha256: createHash('sha256').update(bytes).digest('hex') });
  }
  return { status: html.status, hashes };
});
const state = JSON.parse(await fs.readFile(path.join(runtime, '../balance-acceptance/state.json'), 'utf8'));
let token;
await check('existing-account-origin-login', async () => {
  const response = await request('https://listen-api.takagihub.online/api/user/auth/login', {
    method: 'POST', headers: { ...sourceHeaders, 'Content-Type': 'application/json' },
    body: JSON.stringify({ account: state.buyer.username, password: state.buyer.password }),
  });
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.code, 200);
  token = body.data.token || body.data.accessToken;
  assert.ok(token);
  return { status: response.status, businessCode: body.code };
});
for (const [name, pathname] of [
  ['profile', '/api/user/auth/me'],
  ['categories', '/api/album/category/getBaseCategoryList'],
  ['album', `/api/search/albumInfo/${state.album.id}`],
  ['chapters', `/api/album/trackInfo/findAlbumTrackPage/${state.album.id}/1/5`],
]) {
  await check(`origin-read-${name}`, async () => {
    const response = await request(`https://listen-api.takagihub.online${pathname}`, { headers: { ...sourceHeaders, token } });
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.equal(body.code, 200);
    return { status: response.status, businessCode: body.code };
  });
}
await check('origin-search-read', async () => {
  const response = await request('https://listen-api.takagihub.online/api/search/albumInfo', {
    method: 'POST', headers: { ...sourceHeaders, token, 'Content-Type': 'application/json' },
    body: JSON.stringify({ pageNo: 1, pageSize: 5, keyword: '验收' }),
  });
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.equal(body.code, 200);
  return { status: response.status, businessCode: body.code };
});
await fs.writeFile(reportPath, JSON.stringify({ at: new Date().toISOString(), results, ownerBrowserAcceptance: 'pending', scope: 'Auth admission, existing account login and reads only; no uploads, purchases, content writes or load tests' }, null, 2));
console.log('Machine checks passed. Owner browser OTP and session revocation acceptance remain required; ready was not changed.');
