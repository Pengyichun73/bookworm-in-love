import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import { test } from 'node:test';

const require = createRequire(import.meta.url);
const ts = require('typescript');
const { createApp } = require('vue');
const source = await readFile(new URL('../src/utils/errors.ts', import.meta.url), 'utf8');

async function loadModule(development) {
  const result = ts.transpileModule(source.replaceAll('import.meta.env.DEV', String(development)), {
    compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 },
  });
  return import(`data:text/javascript;base64,${Buffer.from(result.outputText).toString('base64')}`);
}

async function withHandler(development, action) {
  const previousWindow = globalThis.window;
  const previousConsole = console.error;
  const previousNow = Date.now;
  const target = new EventTarget();
  globalThis.window = target;
  const diagnostics = [];
  console.error = (...values) => diagnostics.push(values);
  const module = await loadModule(development);
  const app = createApp({ render: () => null });
  const notifications = [];
  const dispose = module.installErrorHandling(app, (message, traceId) => notifications.push({ message, traceId }));
  try {
    await action({ ...module, app, target, diagnostics, notifications, dispose });
  } finally {
    dispose();
    console.error = previousConsole;
    Date.now = previousNow;
    if (previousWindow === undefined) delete globalThis.window;
    else globalThis.window = previousWindow;
  }
}

test('UI-01: request failure preserves a valid server trace without changing Error semantics', async () => {
  await withHandler(true, ({ RequestError, app, notifications }) => {
    const failure = new RequestError('synthetic business rejection', 'ABCDEF0123456789ABCDEF0123456789');
    assert.ok(failure instanceof Error);
    assert.equal(failure.message, 'synthetic business rejection');
    app.config.errorHandler(failure);
    assert.equal(notifications[0].traceId, 'abcdef0123456789abcdef0123456789');
    assert.ok(!notifications[0].message.includes('synthetic business rejection'));
  });
});

test('UI-02: malformed and missing IDs never become server trace IDs', async () => {
  await withHandler(true, ({ RequestError, app, notifications }) => {
    app.config.errorHandler(new RequestError('synthetic', 'Bearer synthetic-private'));
    assert.equal(notifications[0].traceId, undefined);
  });
});

test('UI-03: unknown exceptions do not expose messages, stack or arbitrary names', async () => {
  await withHandler(true, ({ app, notifications, diagnostics }) => {
    const failure = new Error('password=synthetic-private');
    failure.name = 'token=synthetic-private';
    app.config.errorHandler(failure);
    assert.equal(notifications.length, 1);
    assert.ok(!JSON.stringify({ notifications, diagnostics }).includes('synthetic-private'));
    assert.equal(diagnostics[0][1].errorType, 'Error');
  });
});

test('UI-04: promise rejection is handled without the native raw rejection output', async () => {
  await withHandler(true, ({ RequestError, target, notifications }) => {
    const event = new Event('unhandledrejection', { cancelable: true });
    Object.defineProperty(event, 'reason', { value: new RequestError('synthetic', '0123456789abcdef0123456789abcdef') });
    assert.equal(target.dispatchEvent(event), false);
    assert.equal(notifications[0].traceId, '0123456789abcdef0123456789abcdef');
  });
});

test('UI-05: duplicate notifications are bounded and become visible after the window', async () => {
  await withHandler(true, ({ app, notifications }) => {
    let current = 10000;
    Date.now = () => current;
    app.config.errorHandler(new Error('first'));
    app.config.errorHandler(new Error('second'));
    assert.equal(notifications.length, 1);
    current = 11000;
    app.config.errorHandler(new Error('third'));
    assert.equal(notifications.length, 2);
  });
});

test('UI-06: distinct server trace IDs are not deduplicated together', async () => {
  await withHandler(true, ({ RequestError, app, notifications }) => {
    app.config.errorHandler(new RequestError('first', '0123456789abcdef0123456789abcdef'));
    app.config.errorHandler(new RequestError('second', 'abcdef0123456789abcdef0123456789'));
    assert.equal(notifications.length, 2);
  });
});

test('UI-07: disposing restores the previous handler and removes the event listener', async () => {
  await withHandler(true, ({ app, target, notifications, dispose }) => {
    dispose();
    assert.equal(app.config.errorHandler, undefined);
    const event = new Event('unhandledrejection', { cancelable: true });
    Object.defineProperty(event, 'reason', { value: new Error('synthetic') });
    assert.equal(target.dispatchEvent(event), true);
    assert.equal(notifications.length, 0);
  });
});

test('UI-08: production mode does not write developer diagnostics', async () => {
  await withHandler(false, ({ app, notifications, diagnostics }) => {
    app.config.errorHandler(new Error('synthetic-private'));
    assert.equal(notifications.length, 1);
    assert.equal(diagnostics.length, 0);
  });
});
