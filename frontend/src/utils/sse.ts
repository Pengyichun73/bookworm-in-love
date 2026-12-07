export async function readSse(body: ReadableStream<Uint8Array>, onEvent: (event: string, data: string) => boolean | void) {
  const reader = body.getReader();
  const decoder = new TextDecoder('utf-8', { fatal: true });
  let buffer = '';
  let event = '';
  let data: string[] = [];
  let total = 0;
  let stopped = false;
  const line = (value: string) => {
    if (!value) {
      if (data.length) stopped = onEvent(event || 'message', data.join('\n')) === false;
      event = ''; data = [];
    } else if (!value.startsWith(':')) {
      const colon = value.indexOf(':');
      const name = colon < 0 ? value : value.slice(0, colon);
      const content = colon < 0 ? '' : value.slice(colon + 1).replace(/^ /, '');
      if (name === 'event') event = content;
      if (name === 'data') data.push(content);
      if (data.reduce((size, text) => size + text.length, 0) > 262144) throw new Error('流式事件过大');
    }
  };
  const consume = (final = false) => {
    let position = 0;
    for (let index = 0; index < buffer.length && !stopped; index++) {
      const character = buffer[index];
      if (character !== '\n' && character !== '\r') continue;
      if (character === '\r' && index === buffer.length - 1 && !final) break;
      line(buffer.slice(position, index));
      if (character === '\r' && buffer[index + 1] === '\n') index++;
      position = index + 1;
    }
    buffer = buffer.slice(position);
    if (buffer.length > 262144) throw new Error('流式帧未正确结束');
  };
  try {
    while (!stopped) {
      const chunk = await reader.read();
      if (chunk.done) { buffer += decoder.decode(); consume(true); break; }
      total += chunk.value.byteLength;
      if (total > 2 * 1024 * 1024) throw new Error('流式响应超过上限');
      buffer += decoder.decode(chunk.value, { stream: true });
      consume();
    }
    if (!stopped && (buffer.length || data.length)) throw new Error('流式响应在半帧处结束');
  } finally { await reader.cancel().catch(() => {}); reader.releaseLock(); }
}
