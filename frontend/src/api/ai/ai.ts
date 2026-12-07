import Service, { type RequestSession } from '../../utils/request';
import type { AiChatRequest, AiChatResponse, AiFeedbackRequest } from './interfaces';
import { apiBaseUrl } from '../../config';
import { readSse } from '../../utils/sse';

class AiService extends Service {
  async stream(data: AiChatRequest, callbacks: { delta: (text: string) => void; status?: (value: string) => void }, options: { signal?: AbortSignal; session?: RequestSession } = {}) {
    if (!apiBaseUrl) throw new Error('当前为离线体验，智能助手尚未连接。');
    const controller = new AbortController();
    const cancel = () => controller.abort(options.signal?.reason);
    if (options.signal?.aborted) cancel(); else options.signal?.addEventListener('abort', cancel, { once: true });
    const timeout = setTimeout(() => controller.abort(), 120000);
    let traceId = '';
    let text = '';
    let result: AiChatResponse | undefined;
    let done = false;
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
        if (event === 'meta') {
          if (traceId || typeof object.traceId !== 'string' || !/^[a-f0-9]{32}$/i.test(object.traceId)) throw new Error('流式追溯号无效');
          traceId = object.traceId;
        } else if (!traceId) throw new Error('缺少流式请求标识');
        else if (event === 'status') {
          if (['retrieving', 'answering'].includes(String(object.stage))) callbacks.status?.(String(object.stage));
        } else if (event === 'delta') {
          if (result || typeof object.text !== 'string' || text.length + object.text.length > 20000) throw new Error('流式正文无效');
          text += object.text; callbacks.delta(object.text);
        } else if (event === 'result') {
          if (result || object.answer !== text || object.traceId !== traceId || !Array.isArray(object.citations) || !Array.isArray(object.toolsUsed)) throw new Error('流式最终结果与正文不一致');
          result = object as unknown as AiChatResponse;
        } else if (event === 'done') {
          if (!result || object.traceId !== traceId) throw new Error('流式终态无效');
          done = true; return false;
        } else if (event === 'error') throw new Error(typeof object.message === 'string' ? object.message : '回答未完成');
      });
      if (!done || !result) throw new Error('连接已结束但回答未完成，未自动重试。');
      return { data: result };
    } catch (failure) {
      const message = failure instanceof Error ? failure.message : '流式回答未完成';
      throw new Error(traceId ? `${message}（追溯号：${traceId}）` : message);
    } finally { clearTimeout(timeout); options.signal?.removeEventListener('abort', cancel); controller.abort(); }
  }

  chat(data: AiChatRequest, options: { signal?: AbortSignal; session?: RequestSession } = {}) {
    return this.post<AiChatResponse>({ url: '/api/ai/chat', data, ...options });
  }

  feedback(data: AiFeedbackRequest, options: { signal?: AbortSignal; session?: RequestSession } = {}) {
    return this.post<void>({ url: '/api/ai/feedback', data, ...options });
  }
}

export const aiService = new AiService();
