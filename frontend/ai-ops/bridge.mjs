const origin = 'http://127.0.0.1:5179';
const reads = /^\/api\/ai\/kb\/(documents|metrics|sources|revisions|feedback)$/;
const writes = [
  ['POST', /^\/api\/ai\/kb\/documents$/],
  ['PUT', /^\/api\/ai\/kb\/documents\/[1-9]\d*$/],
  ['POST', /^\/api\/ai\/kb\/revisions\/[1-9]\d*\/retry$/],
  ['POST', /^\/api\/ai\/kb\/sources\/(faq|album|track|transcript)\/[1-9]\d*\/refresh$/],
  ['PUT', /^\/api\/ai\/kb\/feedback\/[1-9]\d*\/resolution$/],
  ['POST', /^\/api\/ai\/eval\/run$/],
  ['POST', /^\/api\/ai\/eval\/[1-9]\d*\/review$/],
];

export function opsBridge(execFile) {
  const allowWrites = process.env.AI_OPS_ALLOW_WRITES === '1';
  const transport = process.env.AI_OPS_TRANSPORT || 'docker';
  const upstream = process.env.AI_OPS_UPSTREAM || 'http://127.0.0.1:8591';
  const opsKey = process.env.AI_OPS_KEY || '';
  const run = (argumentsList, body = '') => new Promise((resolve, reject) => {
    const child = execFile('docker', argumentsList, { timeout: 25000, maxBuffer: 4 * 1024 * 1024, windowsHide: true, encoding: 'utf8' }, (error, stdout) => {
      if (error) reject(new Error('Docker 内网访问未完成；写操作结果可能未知，请先刷新记录核对。'));
      else resolve(stdout);
    });
    child.stdin?.on('error', () => {});
    child.stdin?.end(body);
  });
  return {
    name: 'bookworm-local-ai-ops',
    configureServer(server) {
      if (!['docker', 'host'].includes(transport)) throw new Error('AI_OPS_TRANSPORT 仅允许 docker 或 host');
      const target = new URL(upstream);
      if (target.protocol !== 'http:' || target.hostname !== '127.0.0.1' || target.username || target.password || target.search || target.hash || target.pathname !== '/') {
        throw new Error('AI_OPS_UPSTREAM 必须为 http://127.0.0.1:端口，不允许远端、凭据或路径');
      }
      server.middlewares.use(async (request, response, next) => {
        if (!['127.0.0.1', '::ffff:127.0.0.1'].includes(request.socket.remoteAddress)
          || request.headers.host !== '127.0.0.1:5179') { response.writeHead(403).end(); return; }
        response.setHeader('Cache-Control', 'no-store');
        response.setHeader('X-Content-Type-Options', 'nosniff');
        response.setHeader('Referrer-Policy', 'no-referrer');
        response.setHeader('Content-Security-Policy', "frame-ancestors 'none'");
        if (!request.url?.startsWith('/api/')) { next(); return; }
        const fail = (status, message) => {
          response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' });
          response.end(JSON.stringify({ code: status, message, data: null }));
        };
        if (request.headers['x-bookworm-ops'] !== '1' || request.headers.origin && request.headers.origin !== origin
          || request.headers['sec-fetch-site'] && request.headers['sec-fetch-site'] !== 'same-origin') {
          fail(403, '仅允许本机工作台的同源请求'); return;
        }
        const method = request.method || 'GET';
        const parsed = new URL(request.url, origin);
        const path = parsed.pathname;
        if ([...parsed.searchParams].some(([name, value]) => {
          if (name === 'kind') return !/^(?:faq|album|track|transcript)$/.test(value);
          if (name === 'sourceId') return method !== 'GET' || path !== '/api/ai/kb/sources'
            || !parsed.searchParams.has('kind') || !/^[1-9]\d{0,15}$/.test(value) || !Number.isSafeInteger(Number(value));
          return !['page', 'size'].includes(name) || !/^[0-9]{1,6}$/.test(value);
        })) { fail(400, '分页或来源参数无效'); return; }
        const readable = method === 'GET' && (reads.test(path) || /^\/api\/ai\/eval\/[1-9]\d*\/report$/.test(path));
        const writable = writes.some(([verb, pattern]) => verb === method && pattern.test(path));
        if (!readable && !writable) { fail(404, '管理路径未开放'); return; }
        if (writable && !allowWrites) { fail(403, '当前工作台为只读模式'); return; }
        if (opsKey.length < 32 || !/^[a-zA-Z0-9_-]+$/.test(opsKey)) { fail(503, '请在本机进程配置与服务端一致的 AI_OPS_KEY，不要填入网页'); return; }
        const chunks = [];
        let bytes = 0;
        try {
          for await (const chunk of request) {
            bytes += chunk.length;
            if (bytes > 512 * 1024) { fail(413, '请求过大'); return; }
            chunks.push(Buffer.from(chunk));
          }
          const body = Buffer.concat(chunks).toString('utf8');
          if (transport === 'host') {
            const result = await fetch(new URL(request.url, target), { method, body: method === 'GET' ? undefined : body,
              redirect: 'error', headers: { 'Content-Type': 'application/json', 'X-AI-Ops-Key': opsKey }, signal: AbortSignal.timeout(20000) });
            const reader = result.body?.getReader();
            const content = [];
            let received = 0;
            if (reader) {
              try {
                while (true) {
                  const nextChunk = await reader.read();
                  if (nextChunk.done) break;
                  received += nextChunk.value.byteLength;
                  if (received > 4 * 1024 * 1024) { await reader.cancel(); throw new Error('管理响应过大'); }
                  content.push(Buffer.from(nextChunk.value));
                }
              } finally { reader.releaseLock(); }
            }
            const text = Buffer.concat(content).toString('utf8');
            response.writeHead(result.status, { 'Content-Type': 'application/json; charset=utf-8' }).end(text);
          } else {
            const containers = (await run(['ps', '--filter', 'label=com.docker.compose.project=bookworm-local',
              '--filter', 'label=com.docker.compose.service=ssh-tunnel', '--format', '{{.ID}}'])).trim().split(/\s+/).filter(Boolean);
            if (containers.length !== 1 || !/^[a-f0-9]{12,64}$/.test(containers[0])) throw new Error('未找到唯一运行中的本项目 SSH 容器；工作台不会自动启动容器');
            const quote = value => '"' + value.replaceAll('\\', '\\\\').replaceAll('"', '\\"').replaceAll('\r', '\\r').replaceAll('\n', '\\n') + '"';
            const config = `header = ${quote('X-AI-Ops-Key: ' + opsKey)}\n${method === 'GET' ? '' : `data-binary = ${quote(body)}\n`}`;
            const output = await run(['exec', '-i', containers[0], 'curl', '--silent', '--show-error', '--max-time', '20',
              '--config', '-', '--request', method, '--header', 'Content-Type: application/json',
              '--write-out', '\n%{http_code}', `http://127.0.0.1:8591${request.url}`], config);
            const boundary = output.lastIndexOf('\n');
            const status = Number(output.slice(boundary + 1));
            if (boundary < 0 || !Number.isInteger(status) || status < 100 || status > 599) throw new Error('内网响应状态无效');
            response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' }).end(output.slice(0, boundary));
          }
        } catch (error) {
          if (!response.headersSent) fail(503, error instanceof Error && transport === 'docker' ? error.message : '内网访问未完成，请核对服务；写操作结果可能未知，不能立即重复创建');
        }
      });
    },
  };
}
