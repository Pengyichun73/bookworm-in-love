import type { App } from 'vue';

export class RequestError extends Error {
  readonly traceId?: string;

  constructor(message: string, traceId?: string | null, readonly code?: number, readonly detail?: unknown) {
    super(message);
    this.name = 'RequestError';
    this.traceId = traceId && /^[a-f0-9]{32}$/i.test(traceId) ? traceId.toLowerCase() : undefined;
  }
}

export function installErrorHandling(app: App, notify: (message: string, traceId?: string) => void) {
  const previousHandler = app.config.errorHandler;
  let lastNotice = '';
  let lastNoticeAt = 0;

  function report(error: unknown, source: 'vue' | 'promise') {
    const traceId = error instanceof RequestError ? error.traceId : undefined;
    const errorType = error instanceof RequestError ? 'RequestError'
      : error instanceof TypeError ? 'TypeError' : error instanceof RangeError ? 'RangeError' : 'Error';
    const noticeKey = `${source}:${errorType}:${traceId || ''}`;
    if (lastNotice === noticeKey && Date.now() - lastNoticeAt < 1000) return;
    lastNotice = noticeKey;
    lastNoticeAt = Date.now();
    notify(error instanceof RequestError ? '请求未完成，请稍后重试。' : '页面暂时无法完成操作，请稍后重试。', traceId);
    if (import.meta.env.DEV) console.error('[bookworm.ui]', { source, errorType, traceId });
  }

  app.config.errorHandler = error => report(error, 'vue');
  const onRejection = (event: PromiseRejectionEvent) => {
    event.preventDefault();
    report(event.reason, 'promise');
  };
  window.addEventListener('unhandledrejection', onRejection);
  return () => {
    app.config.errorHandler = previousHandler;
    window.removeEventListener('unhandledrejection', onRejection);
  };
}
