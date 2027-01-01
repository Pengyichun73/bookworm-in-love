import Service, { type RequestSession } from '../../utils/request';
import type { AiChatRequest, AiChatResponse, AiFeedbackRequest, AiHistoryMessage, AiSessionSummary, AiVersion, AiQuestion } from './interfaces';
import { apiBaseUrl } from '../../config';
import { readSse } from '../../utils/sse';
import type { MediaCard, MediaPatch } from './interfaces';
import { readCards, readPatches } from './mediaCards';

interface StreamCallbacks {
  delta: (text: string) => void;
  status?: (value: string) => void;
  accepted?: (questionId: string) => void;
  meta?: (traceId: string, sessionId: string) => void;
  cards?: (items: MediaCard[]) => void;
  mediaPatch?: (patches: MediaPatch[]) => void;
}

export class AiStreamCancelled extends Error { constructor() { super('已停止生成'); this.name = 'AiStreamCancelled'; } }

export class AiStreamError extends Error {
  constructor(message: string, readonly code: string, readonly revision?: number) { super(message); }
}

type SessionOptions = { signal?: AbortSignal; session?: RequestSession };

class AiService extends Service {
  async stream(data: AiChatRequest, callbacks: StreamCallbacks, options: { signal?: AbortSignal; session?: RequestSession } = {}) {
    if (!apiBaseUrl) throw new Error('当前为离线体验，智能助手尚未连接。');
    const controller = new AbortController();
    const cancel = () => controller.abort(options.signal?.reason);
    if (options.signal?.aborted) cancel(); else options.signal?.addEventListener('abort', cancel, { once: true });
    const timeout = setTimeout(() => controller.abort(), 120000);
    let traceId = '';
    let text = '';
    let result: AiChatResponse | undefined;
    let done = false;
    let modern = false;
    let accepted = '';
    try {
      const token = options.session?.token ?? localStorage.getItem('token');
      const response = await fetch(new URL(apiBaseUrl + '/api/ai/chat/stream', location.origin), {
        method: 'POST', headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream', ...(token ? { token } : {}) },
        body: JSON.stringify(data), signal: controller.signal, redirect: 'error', cache: 'no-store',
      });
      if (!response.ok || !response.headers.get('content-type')?.includes('text/event-stream') || !response.body) throw new Error(`流式服务未就绪（HTTP ${response.status}），未自动重复查询。`);
      await readSse(response.body, (event, payload) => {
        const value: unknown = JSON.parse(payload);
        if (!value || typeof value !== 'object') throw new Error('流式事件格式无效');
        const object = value as Record<string, unknown>;
        if ((object.requestId != null && object.requestId !== data.requestId)
          || (object.sessionId != null && object.sessionId !== data.sessionId)
          || (traceId && object.traceId != null && object.traceId !== traceId)) throw new Error('回答标识与本次请求不一致');
        if (event === 'meta') {
          modern = object.requestId != null;
          if (modern && object.sessionId !== data.sessionId) throw new Error('缺少会话标识');
          if (traceId || typeof object.traceId !== 'string' || !/^[a-f0-9]{32}$/i.test(object.traceId)) throw new Error('流式追溯号无效');
          traceId = object.traceId;
          if (object.sessionId !== undefined && object.sessionId !== data.sessionId) throw new Error('流式会话标识不一致');
          callbacks.meta?.(traceId, data.sessionId);
        } else if (!traceId) throw new Error('缺少流式请求标识');
        else if (event === 'accepted') {
          if (!modern || accepted || object.traceId !== traceId || object.requestId !== data.requestId
            || object.sessionId !== data.sessionId || typeof object.questionId !== 'string'
            || !/^[a-zA-Z0-9_-]{1,100}$/.test(object.questionId)) throw new Error('受理信息不匹配');
          accepted = object.questionId;
          callbacks.accepted?.(accepted);
        } else if (event === 'status') {
          if (['retrieving', 'answering'].includes(String(object.stage))) callbacks.status?.(String(object.stage));
        } else if (event === 'cards' || event === 'media_patch') {
          if (result || controller.signal.aborted) return;
          if (event === 'cards') callbacks.cards?.(readCards(object.items, true));
          else callbacks.mediaPatch?.(readPatches(object.patches));
        } else if (event === 'delta') {
          if (result || typeof object.text !== 'string' || text.length + object.text.length > 20000) throw new Error('流式正文无效');
          text += object.text; callbacks.delta(object.text);
        } else if (event === 'result') {
          if ((modern || object.questionId != null || object.requestId != null) &&
            (!accepted || object.questionId !== accepted || object.requestId !== data.requestId)) throw new Error('未收到匹配的受理信息');
          if (result || object.answer !== text || object.traceId !== traceId || !Array.isArray(object.citations) || !Array.isArray(object.toolsUsed)) throw new Error('流式最终结果与正文不一致');
          result = object as unknown as AiChatResponse;
          result.mediaCards = readCards(object.mediaCards);
        } else if (event === 'done') {
          if (!result || object.traceId !== traceId) throw new Error('流式终态无效');
          done = true; return false;
        } else if (event === 'cancelled') {
          if (object.traceId !== traceId) throw new Error('取消事件追溯号不一致');
          throw new AiStreamCancelled();
        } else if (event === 'error') {
          throw new AiStreamError(typeof object.message === 'string' ? object.message : '回答未完成',
            String(object.code || ''), typeof object.currentRevisionId === 'number' ? object.currentRevisionId : undefined);
        }
      });
      if (!done || !result) throw new Error('连接已结束但回答未完成，未自动重试。');
      return { data: result };
    } catch (failure) {
      if (failure instanceof AiStreamError || failure instanceof AiStreamCancelled || options.signal?.aborted) throw failure;
      const message = failure instanceof Error ? failure.message : '流式回答未完成';
      throw new Error(traceId ? `${message}（追溯号：${traceId}）` : message);
    } finally { clearTimeout(timeout); options.signal?.removeEventListener('abort', cancel); controller.abort(); }
  }

  result(sessionId: string, requestId: string, options: SessionOptions) {
    return this.get<AiVersion>({ url: '/api/ai/chat/result', data: { sessionId, requestId }, ...options });
  }

  questions(id: string, options: SessionOptions) {
    return this.get<AiQuestion[]>({ url: `/api/ai/sessions/${encodeURIComponent(id)}/questions`, ...options });
  }

  continueFrom(id: string, trace: string, options: SessionOptions) {
    return this.post<{ sessionId: string; branched: boolean }>({
      url: `/api/ai/sessions/${encodeURIComponent(id)}/answers/${encodeURIComponent(trace)}/continue`, ...options,
    });
  }

  withdraw(id: string, trace: string, options: SessionOptions) {
    return this.delete<void>({ url: `/api/ai/feedback/${encodeURIComponent(trace)}?sessionId=${encodeURIComponent(id)}`, ...options });
  }

  sessions(options: { signal?: AbortSignal; session?: RequestSession } = {}) { return this.get<AiSessionSummary[]>({ url: '/api/ai/sessions', data: { limit: 30 }, ...options }); }
  messages(sessionId: string, options: { signal?: AbortSignal; session?: RequestSession } = {}) { return this.get<AiHistoryMessage[]>({ url: `/api/ai/sessions/${encodeURIComponent(sessionId)}/messages`, ...options }); }
  removeSession(sessionId: string, options: { signal?: AbortSignal; session?: RequestSession } = {}) { return this.delete<void>({ url: `/api/ai/sessions/${encodeURIComponent(sessionId)}`, ...options }); }
  cancel(traceId: string, sessionId: string, session?: RequestSession) { return this.post<{ traceId: string; status: string }>({ url: '/api/ai/chat/cancel', data: { traceId, sessionId }, keepalive: true, session }); }

  chat(data: AiChatRequest, options: { signal?: AbortSignal; session?: RequestSession } = {}) {
    return this.post<AiChatResponse>({ url: '/api/ai/chat', data, ...options });
  }

  feedback(data: AiFeedbackRequest, options: { signal?: AbortSignal; session?: RequestSession } = {}) {
    return this.post<void>({ url: '/api/ai/feedback', data, ...options });
  }
}

export const aiService = new AiService();
