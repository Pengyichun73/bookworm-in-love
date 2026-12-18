import { config } from "./config.js";

export class BookwormApiError extends Error {
  constructor(readonly status: number, message: string) { super(message); }
}

export function bookwormGet(path: string, signal?: AbortSignal, authorization?: string): Promise<unknown> {
  return bookwormRequest("GET", path, undefined, signal, authorization);
}

export function bookwormPost(path: string, body: unknown, signal?: AbortSignal, authorization?: string): Promise<unknown> {
  return bookwormRequest("POST", path, body, signal, authorization);
}

async function bookwormRequest(method: "GET" | "POST", path: string, payload: unknown, signal?: AbortSignal, authorization?: string): Promise<unknown> {
  const route = path.replace(/^\/+/, "").split("?")[0];
  const allowed = method === "GET" || route === "api/search/albumInfo" || route.startsWith("api/user/mcp/personal/");
  if (!allowed) throw new Error("Invalid internal API route");
  const url = new URL(path.replace(/^\/+/, ""), config.apiBaseUrl);
  if (url.origin !== config.apiBaseUrl.origin) throw new Error("Invalid internal API route");
  let response: Response;
  try {
    response = await fetch(url, {
      method,
      headers: { Accept: "application/json", ...(payload === undefined ? {} : { "Content-Type": "application/json" }), ...(authorization ? { "X-Bookworm-Mcp-Authorization": authorization } : {}) },
      body: payload === undefined ? undefined : JSON.stringify(payload),
      signal: AbortSignal.any([signal ?? new AbortController().signal, AbortSignal.timeout(12_000)])
    });
  } catch { throw new BookwormApiError(503, "Bookworm API is temporarily unavailable. Try again later."); }
  if (!response.ok) throw new BookwormApiError(response.status, safeFailure(response.status));
  const body = await response.json() as { code?: number; data?: unknown };
  if (typeof body.code === "number" && body.code !== 200) {
    const status = [400, 401, 403, 404, 409, 429].includes(body.code) ? body.code : 503;
    throw new BookwormApiError(status, safeFailure(status));
  }
  return body.data ?? body;
}

function safeFailure(status: number): string {
  switch (status) {
    case 400: return "Bookworm rejected the request parameters (400).";
    case 401: return "Bookworm authorization is invalid, expired, or revoked (401).";
    case 403: return "Bookworm denied this operation: insufficient scope or resource permission (403).";
    case 404: return "The requested item is unavailable (404).";
    case 409: return "Bookworm could not apply the request in its current state (409).";
    case 429: return "Bookworm rate limit reached (429). Try again later.";
    default: return "Bookworm upstream service could not complete this request (service_unavailable).";
  }
}
