import { businessHeaders, classifyRequest, maximumRequestBytes } from './routes.mjs';
import { verifyAccess } from './access.mjs';
import { responseCacheControl } from './cache-policy.mjs';

const publicHost = 'listen.takagihub.online';
const apiOrigin = 'https://listen-api.takagihub.online';
const vercelOrigin = 'https://bookworm-in-love-web.vercel.app';

function failure(status, message) {
  return Response.json({ code: status, message, data: null }, { status, headers: { 'Cache-Control': 'no-store' } });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const certificateValidation = ['GET', 'HEAD'].includes(request.method)
      && /^\/\.well-known\/(acme-challenge|vercel)\/[a-zA-Z0-9._/-]+$/.test(url.pathname);
    const oauthProtocol = (request.method === 'GET' && (
        url.pathname === '/oauth/jwks'
        || url.pathname === '/oauth/authorize'
        || url.pathname === '/oauth/.well-known/oauth-authorization-server'))
      || (request.method === 'POST' && (url.pathname === '/oauth/token' || url.pathname === '/oauth/revoke'));
    if (url.hostname !== publicHost || (!certificateValidation && !oauthProtocol && !await verifyAccess(request, env))) return failure(403, 'Access required');
    if (!env.ORIGIN_CLIENT_ID || !env.ORIGIN_CLIENT_SECRET || !env.VERCEL_ORIGIN_KEY) return failure(503, 'Gateway configuration unavailable');
    const route = classifyRequest(request.method, url.pathname);
    if (route?.kind === 'api' && !url.pathname.startsWith('/backend/api/') && !url.pathname.startsWith('/oauth/')) return failure(404, 'Not found');
    const reserved = /^\/(?:backend|api|media|live-ws|actuator|admin|service-[^/]+)(?:\/|$)/.test(url.pathname);
    if (!route && (reserved || !['GET', 'HEAD'].includes(request.method))) return failure(404, 'Not found');
    if (!route && /(?:^|\/)(?:\.git|\.env|\.design)(?:[./]|$)/.test(url.pathname)) return failure(404, 'Not found');
    const length = request.headers.get('content-length');
    if (length !== null && (!/^\d+$/.test(length) || Number(length) > maximumRequestBytes)) return failure(413, 'Request too large');
    const upstream = new URL(route ? apiOrigin : vercelOrigin);
    upstream.pathname = route ? route.upstreamPath : url.pathname;
    upstream.search = url.search;
    const headers = businessHeaders(request.headers);
    if (route) {
      headers.set('CF-Access-Client-Id', env.ORIGIN_CLIENT_ID);
      headers.set('CF-Access-Client-Secret', env.ORIGIN_CLIENT_SECRET);
      if (route.kind === 'media') {
        headers.delete('token');
        headers.delete('refreshtoken');
      }
    } else {
      headers.delete('token');
      headers.delete('refreshtoken');
      headers.set('X-Bookworm-Origin-Key', env.VERCEL_ORIGIN_KEY);
    }
    try {
      const response = await fetch(upstream, {
        method: request.method,
        headers,
        body: ['GET', 'HEAD'].includes(request.method) ? undefined : request.body,
        redirect: 'manual',
        cf: { cacheTtl: 0, cacheEverything: false },
      });
      const outgoing = new Headers(response.headers);
      outgoing.set('Cache-Control', responseCacheControl(request.method, url.pathname, response.status));
      outgoing.set('CDN-Cache-Control', 'no-store');
      outgoing.set('Cloudflare-CDN-Cache-Control', 'no-store');
      outgoing.set('X-Content-Type-Options', 'nosniff');
      outgoing.set('Referrer-Policy', 'strict-origin-when-cross-origin');
      outgoing.delete('set-cookie');
      outgoing.delete('server');
      const location = outgoing.get('location');
      if (location) {
        const redirect = new URL(location, upstream);
        const consentOnSite = redirect.protocol === 'https:' && redirect.host === publicHost && redirect.pathname === '/mcp/consent';
        if (consentOnSite) outgoing.set('location', redirect.toString());
        else if (redirect.origin === upstream.origin) {
          redirect.protocol = 'https:';
          redirect.host = publicHost;
          if (route?.kind === 'api') redirect.pathname = `/backend${redirect.pathname}`;
          outgoing.set('location', redirect.toString());
        } else {
          return failure(502, 'Unexpected upstream redirect');
        }
      }
      return new Response(response.body, { status: response.status, statusText: response.statusText, headers: outgoing });
    } catch {
      return failure(503, 'Backend unavailable');
    }
  },
};
