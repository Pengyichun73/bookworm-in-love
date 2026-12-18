import { createRemoteJWKSet, jwtVerify } from "jose";
import { OAuthError, OAuthErrorCode, type AuthInfo } from "@modelcontextprotocol/server";
import type { OAuthTokenVerifier } from "@modelcontextprotocol/express";
import { config } from "./config.js";

const jwks = createRemoteJWKSet(config.jwksUrl, { timeoutDuration: 5_000, cooldownDuration: 30_000, cacheMaxAge: 10 * 60_000 });

export const tokenVerifier: OAuthTokenVerifier = {
  async verifyAccessToken(token): Promise<AuthInfo> {
    if (token.startsWith("bwm_")) return verifyApiKey(token);
    try {
      const { payload } = await jwtVerify(token, jwks, { issuer: config.issuer, audience: config.audience, algorithms: ["ES256", "RS256"], requiredClaims: ["sub", "exp", "iat"] });
      const rawScopes = payload.scope ?? payload.scopes;
      const scopes = Array.isArray(rawScopes) ? rawScopes.filter((scope): scope is string => typeof scope === "string") : typeof rawScopes === "string" ? rawScopes.split(/\s+/).filter(Boolean) : [];
      if (typeof payload.sub !== "string" || scopes.length === 0 || typeof payload.exp !== "number") throw new Error("Required token claims are missing");
      const currentScopes = await currentScopesFor(token);
      return { token, clientId: typeof payload.client_id === "string" ? payload.client_id : "unknown-client", scopes: currentScopes, expiresAt: payload.exp, resource: new URL(config.audience), extra: { subject: payload.sub } };
    } catch { throw new OAuthError(OAuthErrorCode.InvalidToken, "Access token is invalid, expired, or not issued for Bookworm MCP"); }
  }
};

export function requireScope(auth: AuthInfo | undefined, scope: string): string {
  if (!auth?.token) throw new OAuthError(OAuthErrorCode.InvalidToken, "Project OAuth authorization is required");
  if (!auth.scopes.includes(scope)) throw new OAuthError(OAuthErrorCode.InsufficientScope, `This tool requires the ${scope} permission`);
  return `Bearer ${auth.token}`;
}

async function currentScopesFor(token: string): Promise<string[]> {
  let response: Response;
  try {
    response = await fetch(new URL("/oauth/inspect", config.apiBaseUrl), { method: "POST", headers: { Accept: "application/json", Authorization: `Bearer ${token}` }, signal: AbortSignal.timeout(5_000) });
  } catch { throw new OAuthError(OAuthErrorCode.InvalidToken, "MCP authorization could not be confirmed"); }
  if (!response.ok) throw new OAuthError(response.status === 403 ? OAuthErrorCode.InsufficientScope : OAuthErrorCode.InvalidToken, "Access token is invalid, expired, or revoked");
  const body = await response.json() as { scopes?: unknown };
  const scopes = Array.isArray(body.scopes) ? body.scopes.filter((scope): scope is string => typeof scope === "string") : [];
  if (scopes.length === 0) throw new OAuthError(OAuthErrorCode.InsufficientScope, "This connection has no remaining MCP permissions");
  return scopes;
}

async function verifyApiKey(token: string): Promise<AuthInfo> {
  let response: Response;
  try {
    response = await fetch(new URL("/oauth/inspect", config.apiBaseUrl), { method: "POST", headers: { Accept: "application/json", Authorization: `Bearer ${token}` }, signal: AbortSignal.timeout(5_000) });
  } catch { throw new OAuthError(OAuthErrorCode.InvalidToken, "API key could not be confirmed"); }
  if (!response.ok) throw new OAuthError(response.status === 403 ? OAuthErrorCode.InsufficientScope : OAuthErrorCode.InvalidToken, "API key is invalid or revoked");
  const body = await response.json() as { scopes?: unknown; sub?: unknown };
  const scopes = Array.isArray(body.scopes) ? body.scopes.filter((scope): scope is string => typeof scope === "string") : [];
  if (typeof body.sub !== "string" || scopes.length === 0) throw new OAuthError(OAuthErrorCode.InsufficientScope, "This API key has no remaining MCP permissions");
  return { token, clientId: "api-key", scopes, expiresAt: Math.floor(Date.now() / 1000) + 86_400, resource: new URL(config.audience), extra: { subject: body.sub } };
}
