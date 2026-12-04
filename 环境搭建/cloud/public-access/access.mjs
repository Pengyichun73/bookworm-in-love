let cachedKeys;
let cachedIssuer;
let keysExpireAt = 0;

function decodePart(part) {
  const binary = atob(part.replace(/-/g, '+').replace(/_/g, '/'));
  return Uint8Array.from(binary, character => character.charCodeAt(0));
}

export async function verifyAccess(request, env) {
  const token = request.headers.get('Cf-Access-Jwt-Assertion');
  if (!token || token.length > 16384 || !env.ACCESS_TEAM_DOMAIN || !env.ACCESS_AUDIENCE) return false;
  try {
    const issuer = new URL(env.ACCESS_TEAM_DOMAIN);
    if (issuer.protocol !== 'https:' || !issuer.hostname.endsWith('.cloudflareaccess.com') || issuer.pathname !== '/') return false;
    const parts = token.split('.');
    if (parts.length !== 3) return false;
    const header = JSON.parse(new TextDecoder().decode(decodePart(parts[0])));
    const claims = JSON.parse(new TextDecoder().decode(decodePart(parts[1])));
    const now = Math.floor(Date.now() / 1000);
    const audiences = Array.isArray(claims.aud) ? claims.aud : [claims.aud];
    if (header.alg !== 'RS256' || typeof header.kid !== 'string' || claims.iss !== issuer.origin
      || !audiences.includes(env.ACCESS_AUDIENCE) || !Number.isFinite(claims.exp) || claims.exp <= now
      || (claims.nbf !== undefined && (!Number.isFinite(claims.nbf) || claims.nbf > now + 30))) return false;
    if (!cachedKeys || cachedIssuer !== issuer.origin || Date.now() >= keysExpireAt) {
      const response = await fetch(new URL('/cdn-cgi/access/certs', issuer), { signal: AbortSignal.timeout(10000) });
      if (!response.ok) return false;
      const jwks = await response.json();
      if (!Array.isArray(jwks.keys)) return false;
      cachedKeys = jwks.keys;
      cachedIssuer = issuer.origin;
      keysExpireAt = Date.now() + 300000;
    }
    const key = cachedKeys.find(candidate => candidate.kid === header.kid && candidate.kty === 'RSA'
      && (!candidate.alg || candidate.alg === 'RS256') && (!candidate.use || candidate.use === 'sig'));
    if (!key) { keysExpireAt = 0; return false; }
    const imported = await crypto.subtle.importKey('jwk', key, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
    return crypto.subtle.verify('RSASSA-PKCS1-v1_5', imported, decodePart(parts[2]), new TextEncoder().encode(`${parts[0]}.${parts[1]}`));
  } catch {
    return false;
  }
}
