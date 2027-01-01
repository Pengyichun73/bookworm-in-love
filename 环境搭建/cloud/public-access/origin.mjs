import http from 'node:http';
import { Transform } from 'node:stream';
import { businessHeaders, classifyRequest, maximumRequestBytes } from './routes.mjs';
import { responseCacheControl } from './cache-policy.mjs';

const port = 18750;

http.createServer((request, response) => {
  const target = new URL(request.url, 'http://127.0.0.1');
  const route = classifyRequest(request.method, target.pathname);
  if (!route || !request.url.startsWith('/')) {
    response.writeHead(404, { 'Cache-Control': 'no-store' }).end();
    return;
  }
  const headers = businessHeaders(new Headers(Object.entries(request.headers).flatMap(([name, value]) =>
    value === undefined ? [] : [[name, Array.isArray(value) ? value.join(', ') : value]],
  )));
  if (route.kind === 'media') {
    headers.delete('token');
    headers.delete('refreshtoken');
  }
  // Node 默认不为 DELETE 自动分块，精听移除与清除需要把确认正文转交网关。
  if (request.method === 'DELETE' && route.originPath.startsWith('/api/user/study/')) {
    headers.set('transfer-encoding', 'chunked');
  }
  let received = 0;
  const upstream = http.request({
    hostname: '127.0.0.1',
    port: route.kind === 'api' ? 8500 : 19000,
    method: request.method,
    path: route.originPath + target.search,
    headers: Object.fromEntries(headers),
  }, incoming => {
    const outgoing = { ...incoming.headers, 'cache-control': responseCacheControl(request.method, target.pathname, incoming.statusCode), 'cdn-cache-control': 'no-store', 'x-content-type-options': 'nosniff' };
    delete outgoing['set-cookie'];
    incoming.on('error', () => response.destroy());
    response.writeHead(incoming.statusCode || 502, outgoing);
    incoming.pipe(response);
  });
  upstream.setTimeout(180000, () => upstream.destroy(new Error('Origin timeout')));
  upstream.on('error', () => {
    if (response.writableEnded || response.destroyed) return;
    if (!response.headersSent) response.writeHead(503, { 'Cache-Control': 'no-store' });
    response.end();
  });
  request.on('aborted', () => upstream.destroy());
  request.on('error', () => upstream.destroy());
  response.on('error', () => upstream.destroy());
  response.on('close', () => { if (!response.writableFinished) upstream.destroy(); });
  const limiter = new Transform({
    transform(chunk, encoding, callback) {
      received += chunk.length;
      if (received > maximumRequestBytes) {
        if (!response.headersSent) response.writeHead(413, { 'Cache-Control': 'no-store' });
        response.end();
        callback(new Error('Request too large'));
      } else callback(null, chunk);
    },
  });
  limiter.on('error', () => upstream.destroy());
  request.pipe(limiter).pipe(upstream);
}).listen(port, '127.0.0.1', () => console.log(`Bookworm origin listening on 127.0.0.1:${port}`));
