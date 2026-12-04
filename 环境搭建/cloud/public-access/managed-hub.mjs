import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';

export async function hub(method, params) {
  const config = await fs.readFile(path.join(os.homedir(), '.codex/config.toml'), 'utf8');
  const section = config.match(/^\[mcp_servers\.magpie\]\s*\r?\n([\s\S]*?)(?=^\[|$(?![\s\S]))/m);
  const address = section?.[1].match(/^url\s*=\s*["']([^"']+)["']/m)?.[1];
  if (!address) throw new Error('Current Magpie Hub is not configured');
  const url = new URL(address);
  if (!['127.0.0.1', 'localhost', '[::1]'].includes(url.hostname) || !['http:', 'https:'].includes(url.protocol)) throw new Error('Only the configured loopback Hub is supported');
  const id = crypto.randomUUID();
  const response = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json, text/event-stream' },
    body: JSON.stringify({ jsonrpc: '2.0', id, method, params }),
    signal: AbortSignal.timeout(120000),
  });
  if (!response.ok) throw new Error(`Magpie Hub HTTP ${response.status}`);
  const text = await response.text();
  const envelope = text.trim().startsWith('{') ? JSON.parse(text) : text.split('\n')
    .filter(line => line.startsWith('data:')).map(line => JSON.parse(line.slice(5).trim())).find(item => item.id === id);
  if (!envelope || envelope.error) throw new Error('Magpie Hub returned an invalid RPC result');
  return envelope.result;
}

export async function discoverTools() {
  return (await hub('tools/list', {})).tools;
}

export async function callTool(name, args) {
  let result = await hub('tools/call', { name, arguments: args });
  for (let depth = 0; depth < 6; depth++) {
    if (result?.isError) {
      const text = result.content?.filter(item => item.type === 'text').map(item => item.text).join('\n') || '';
      const safe = text.match(/(?:HTTP \d{3}|access\.api\.error\.[a-z_]+|asks for a sign-in|EOF|timed?\s*out|rate.limit[^\n]{0,80})/gi)?.join(', ') || 'inspect managed connection';
      throw new Error(`${name}: ${safe}`);
    }
    if (result?.content) {
      const text = result.content.filter(item => item.type === 'text').map(item => item.text).join('\n');
      result = JSON.parse(text);
      continue;
    }
    if (result?.error || (typeof result?.code === 'number' && result.code !== 0)) throw new Error(`${name} returned an error`);
    return result;
  }
  throw new Error('Unexpected managed response nesting');
}
