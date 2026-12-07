import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import { resolve } from 'node:path';
import ts from '../../frontend/node_modules/typescript/lib/typescript.js';

const source = await fs.readFile(new URL('../../frontend/src/utils/sse.ts', import.meta.url), 'utf8');
const compiled = ts.transpileModule(source, { compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext } }).outputText;
const { readSse } = await import('data:text/javascript;base64,' + Buffer.from(compiled).toString('base64'));
let passed = 0;
function body(value, split = 1) {
  const bytes = new TextEncoder().encode(value);
  let index = 0;
  return new ReadableStream({ pull(controller) { if (index >= bytes.length) controller.close(); else { controller.enqueue(bytes.slice(index, index + split)); index += split; } } });
}
const events = [];
await readSse(body(': keepalive\r\nevent: delta\r\ndata: 第一行\r\ndata: 第二行\r\n\r\nevent: done\r\ndata: {}\r\n\r\n'), (event, data) => { events.push([event, data]); if (event === 'done') return false; });
assert.deepEqual(events, [['delta', '第一行\n第二行'], ['done', '{}']]); passed++;
await assert.rejects(() => readSse(body('event: delta\ndata: unfinished'), () => {}), /半帧/); passed++;
await assert.rejects(() => readSse(body('data: ' + 'x'.repeat(262150), 8192), () => {}), /过大|结束/); passed++;
const carriage = [];
await readSse(body('event: delta\rdata: 正文\r\r'), (event, data) => { carriage.push([event, data]); });
assert.deepEqual(carriage, [['delta', '正文']]); passed++;
let cancelled = false;
const stoppable = new ReadableStream({ start(controller) { controller.enqueue(new TextEncoder().encode('event: done\ndata: {}\n\n')); }, cancel() { cancelled = true; } });
await readSse(stoppable, () => false); assert.equal(cancelled, true); passed++;
if (process.argv[2]) {
  for (const name of ['business-stream.sse', 'bounded-analysis-reject.sse', 'real-model-0.sse', 'real-model-1.sse']) {
    const raw = await fs.readFile(resolve(process.argv[2], name), 'utf8');
    let trace = ''; let text = ''; let result; let done = false;
    await readSse(body(raw, 7), (event, data) => {
      const value = JSON.parse(data);
      if (event === 'meta') trace = value.traceId;
      if (event === 'delta') text += value.text;
      if (event === 'result') result = value;
      if (event === 'done') { assert.equal(value.traceId, trace); assert.equal(result?.traceId, trace); assert.equal(result?.answer, text); done = true; return false; }
      if (event === 'error') throw new Error('Real runtime stream failed');
    });
    assert.equal(done, true); passed++;
  }
}
console.log(`SSE_CHECKS_PASSED=${passed}; scope=UTF8/CRLF/multiline/bounds/terminal-cancel`);
