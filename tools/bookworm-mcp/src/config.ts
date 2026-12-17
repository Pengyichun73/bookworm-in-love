function required(name: string): string {
  const value = process.env[name]?.trim();
  if (!value) throw new Error(`Required environment variable ${name} is missing`);
  return value;
}

function httpsUrl(name: string): URL {
  const value = new URL(required(name));
  if (value.protocol !== "https:") throw new Error(`${name} must use HTTPS`);
  return value;
}

export const config = Object.freeze({
  port: Number(process.env.PORT ?? 18760),
  apiBaseUrl: new URL(required("BOOKWORM_API_BASE_URL")),
  issuer: httpsUrl("BOOKWORM_MCP_ISSUER").href.replace(/\/$/, ""),
  jwksUrl: httpsUrl("BOOKWORM_MCP_JWKS_URL"),
  audience: httpsUrl("BOOKWORM_MCP_AUDIENCE").href,
  allowedHost: required("BOOKWORM_MCP_ALLOWED_HOST")
});

if (!Number.isInteger(config.port) || config.port < 1 || config.port > 65535) {
  throw new Error("PORT must be a valid TCP port");
}

if (config.apiBaseUrl.protocol !== "http:" && config.apiBaseUrl.protocol !== "https:") {
  throw new Error("BOOKWORM_API_BASE_URL must use HTTP or HTTPS");
}
