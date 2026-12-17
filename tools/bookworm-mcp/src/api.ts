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
  if (!response.ok) throw new BookwormApiError(response.status, response.status === 404 ? "The requested item is unavailable." : "Bookworm could not complete this request.");
  const body = await response.json() as { code?: number; data?: unknown };
  if (typeof body.code === "number" && body.code !== 200) throw new BookwormApiError(body.code === 404 ? 404 : 503, "Bookworm could not complete this request.");
  return body.data ?? body;
}
