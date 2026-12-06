import assert from 'node:assert/strict';
import { responseCacheControl } from '../../环境搭建/cloud/public-access/cache-policy.mjs';
import worker from '../../环境搭建/cloud/public-access/worker.mjs';

let checks = 0;
for (const path of ['/backend/api/user/auth/me', '/backend/api/order/orderInfo/trade', '/backend/api/account/userAccount/summary',
  '/backend/api/album/trackInfo/play/1', '/backend/api/album/transcripts/tracks/1', '/backend/api/ai/chat', '/', '/login',
  '/media/tingshu/private/user.png', '/media/tingshu/abc.mp3', '/assets/index.js']) {
  assert.equal(responseCacheControl('GET', path, 200), 'private, no-store'); checks++;
}
for (const path of ['/assets/index-B9_8BZe6.css', '/assets/TrackView-B8Ogivf_.js', '/avatars/listener-mint.svg', '/media/tingshu/15f612a6e6bc702fd05bef6913acce6b.png']) {
  assert.match(responseCacheControl('GET', path, 200), /^private, max-age=/); checks++;
  assert.match(responseCacheControl('HEAD', path, 304), /^private, max-age=/); checks++;
  for (const status of [201, 206, 302, 400, 401, 403, 404, 500, 503]) {
    assert.equal(responseCacheControl('GET', path, status), 'private, no-store'); checks++;
  }
  for (const method of ['POST', 'PUT', 'DELETE']) {
    assert.equal(responseCacheControl(method, path, 200), 'private, no-store'); checks++;
  }
  const response = await worker.fetch(new Request('https://listen.takagihub.online' + path), {});
  assert.equal(response.status, 403); checks++;
  assert.match(response.headers.get('Cache-Control'), /no-store/); checks++;
}
assert.match(responseCacheControl('GET', '/assets/index-B9_8BZe6.css', 200), /immutable/); checks++;
assert.doesNotMatch(responseCacheControl('GET', '/avatars/listener-mint.svg', 200), /immutable/); checks++;
console.log(JSON.stringify({ checks, passed: true, networkRequests: 0 }));
