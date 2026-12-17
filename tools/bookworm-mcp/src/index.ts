#!/usr/bin/env node
import { createMcpExpressApp, getOAuthProtectedResourceMetadataUrl, requireBearerAuth } from "@modelcontextprotocol/express";
import { createMcpHandler, McpServer, type AuthInfo, type OAuthProtectedResourceMetadata } from "@modelcontextprotocol/server";
import type { Request } from "express";
import { toNodeHandler } from "@modelcontextprotocol/node";
import { config } from "./config.js";
import { tokenVerifier } from "./auth.js";
import { registerTools } from "./tools.js";
import { MCP_PROFILES, readProfile } from "./profiles.js";

const serverUrl = new URL(config.audience);
const handler = createMcpHandler(({ authInfo }) => {
  const server = new McpServer({ name: "bookworm-mcp-server", version: "0.1.0" });
  if (authInfo) registerTools(server, authInfo);
  return server;
});
const app = createMcpExpressApp({ host: "127.0.0.1", allowedHosts: [config.allowedHost, "127.0.0.1", "localhost"] });
const nodeHandler = toNodeHandler(handler);
const requireAuth = requireBearerAuth({
  verifier: tokenVerifier,
  requiredScopes: [],
  expectedResource: serverUrl,
  resourceMetadataUrl: getOAuthProtectedResourceMetadataUrl(serverUrl)
});

app.get("/health", (_request, result) => result.status(200).json({ status: "ok", service: "bookworm-mcp-server" }));
const resourceMetadata: OAuthProtectedResourceMetadata = {
  resource: config.audience,
  authorization_servers: [config.issuer],
  scopes_supported: ["catalog:read", "lyrics:read_published", "community:read_public", "recommendations:personalize", "library:read_self", "history:read_self", "playback:read_self", "profile:read_self", "assistant:messages_read", "library:write", "community:write", "playback:write_self", "assistant:history_delete", "recommendations:refresh", "creator:read_own", "creator:metadata_write", "creator:subtitle_submit"]
};
const metadataPath = new URL(getOAuthProtectedResourceMetadataUrl(serverUrl)).pathname;
app.get(metadataPath, (_request, result) => result
  .set("Access-Control-Allow-Origin", "*")
  .set("Cache-Control", "public, max-age=300")
  .status(200)
  .json(resourceMetadata));
app.all("/mcp", requireAuth, (request: Request & { auth?: AuthInfo }, result) => {
  const query = readProfile(request.query.profile);
  const header = readProfile(request.get("x-bookworm-mcp-profile"));
  if ((query.present && !query.profile) || (header.present && !header.profile) || (query.profile && header.profile && query.profile !== header.profile)) {
    result.status(400).json({ error: "invalid_profile", profiles: MCP_PROFILES });
    return;
  }
  const profile = query.profile ?? header.profile ?? "public";
  if (request.auth) request.auth = { ...request.auth, extra: { ...request.auth.extra, profile } };
  void nodeHandler(request, result, request.body);
});

app.listen(config.port, "127.0.0.1", () => {
  console.error(`bookworm-mcp-server listening on 127.0.0.1:${config.port}/mcp`);
});
