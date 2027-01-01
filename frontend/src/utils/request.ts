import { apiBaseUrl, uploadBaseUrl } from '../config';
import { resolveMediaUrl } from './media';
import { RequestError } from './errors';

export interface RequestResponse<T = unknown> {
  code: number;
  message: string;
  data: T;
  success?: boolean;
  traceId?: string;
}

export interface RequestSession { token: string; refreshToken?: string }

interface RequestOptions {
  includeErrorDetail?: boolean;
  headers?: Record<string, string>;
  url?: string;
  method?: string;
  data?: object;
  loading?: boolean;
  baseUrl?: string;
  keepalive?: boolean;
  session?: RequestSession;
  signal?: AbortSignal;
}

export default class Service {
  async api<T>(options: RequestOptions): Promise<RequestResponse<T>> {
    if (!apiBaseUrl) throw new Error('当前为离线体验，账号与内容服务尚未连接。');
    const method = options.method || 'GET';
    const multipart = options.data instanceof FormData;
    const headers: Record<string, string> = { ...(multipart || options.data instanceof URLSearchParams ? {} : { 'Content-Type': 'application/json; charset=UTF-8' }), ...options.headers };
    const token = options.session ? options.session.token : localStorage.getItem('token');
    const refreshToken = options.session ? options.session.refreshToken : localStorage.getItem('refreshToken');
    if (token) headers.token = token;
    if (refreshToken) headers.refreshToken = refreshToken;
    const requestUrl = new URL((options.baseUrl || apiBaseUrl) + (options.url || ''), location.origin);
    if (method === 'GET' && options.data) {
      Object.entries(options.data).forEach(([key, value]) => {
        if (value !== undefined && value !== null) requestUrl.searchParams.set(key, String(value));
      });
    }
    const controller = new AbortController();
    const cancel = () => controller.abort(options.signal?.reason);
    if (options.signal?.aborted) cancel();
    else options.signal?.addEventListener('abort', cancel, { once: true });
    const timeout = setTimeout(() => controller.abort(new DOMException('请求超时', 'TimeoutError')), multipart ? 180000 : 30000);
    try {
      const response = await fetch(requestUrl, {
        method,
        headers,
        body: method === 'GET' || !options.data ? undefined : multipart ? options.data as FormData : options.data instanceof URLSearchParams ? options.data : JSON.stringify(options.data),
        signal: controller.signal,
        keepalive: options.keepalive,
      });
      const pickTraceId = (...candidates: unknown[]) => {
        for (const candidate of candidates) {
          const token = typeof candidate === 'string' ? candidate.split(',')[0]?.trim() : undefined;
          if (token && /^[a-f0-9]{32}$/i.test(token)) return token;
        }
        return null;
      };
      const withTrace = (message: string, traceId?: string | null) => traceId
        ? `${message}（追溯号：${traceId}）` : message;
      const result = await response.text().then(text => JSON.parse(text, function (key, value: unknown) {
        if (key === 'coverUrl' && 'coverStatus' in this) return value;
        return typeof value === 'string' && !multipart && !['heroBgUrl', 'canvasUrl', 'canvasPosterUrl'].includes(key) ? resolveMediaUrl(value) : value;
      }) as RequestResponse<T>).catch(() => null);
      const traceId = pickTraceId(response.headers.get('X-Trace-Id'), result?.traceId);
      const detail = options.includeErrorDetail ? result?.data : undefined;
      if (!response.ok) throw new RequestError(withTrace(`请求未完成（HTTP ${response.status}），请稍后重试。`, traceId), traceId, response.status, detail);
      if (!result) throw new RequestError(withTrace('服务返回格式异常，请稍后重试。', traceId), traceId);
      if (result.code !== 200) throw new RequestError(withTrace(result.message || '请求未完成，请稍后重试。', traceId), traceId, result.code, detail);
      return result;
    } finally {
      clearTimeout(timeout);
      options.signal?.removeEventListener('abort', cancel);
    }
  }

  get<T>(options: RequestOptions) { return this.api<T>({ ...options, method: 'GET' }); }
  upload<T>(url: string, file: File, fields: Record<string, string> = {}, options: { signal?: AbortSignal } = {}) {
    const form = new FormData();
    form.append('file', file);
    Object.entries(fields).forEach(([name, value]) => form.append(name, value));
    return this.api<T>({ url, method: 'POST', data: form, baseUrl: uploadBaseUrl, signal: options.signal });
  }
  post<T>(options: RequestOptions) { return this.api<T>({ ...options, method: 'POST' }); }
  put<T>(options: RequestOptions) { return this.api<T>({ ...options, method: 'PUT' }); }
  delete<T>(options: RequestOptions) { return this.api<T>({ ...options, method: 'DELETE' }); }
}
