import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import { execFile } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { opsBridge } from './ai-ops/bridge.mjs';

const root = fileURLToPath(new URL('./ai-ops', import.meta.url));

export default defineConfig({
  root,
  publicDir: false,
  envDir: root,
  define: { __AI_OPS_WRITES__: JSON.stringify(process.env.AI_OPS_ALLOW_WRITES === '1') },
  plugins: [vue(), opsBridge(execFile)],
  server: {
    host: '127.0.0.1', port: 5179, strictPort: true, open: false, cors: false,
    allowedHosts: ['127.0.0.1'],
    fs: { strict: true, allow: [root], deny: ['**/.env*', '**/.git/**', '**/.design/**', '**/*.{pem,key,jks,p12,pfx}'] },
  },
  build: {
    outDir: fileURLToPath(new URL('./.design/cloud-deployment/ai-ops-dist', import.meta.url)),
    emptyOutDir: true, sourcemap: false,
  },
});
