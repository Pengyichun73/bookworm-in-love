import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';

export default defineConfig({
  plugins: [vue()],
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    fs: {
      deny: ['.env', '.env.*', '**/.git/**', '**/.design/**', '**/*.{jks,key,keystore,p12,pfx,pem,crt}'],
    },
    proxy: {
      '^/backend/api/': {
        target: 'http://127.0.0.1:8500',
        rewrite: path => path.replace(/^\/backend/, ''),
      },
      '^/live-ws/api/websocket/': {
        target: 'http://127.0.0.1:8581',
        ws: true,
        rewrite: path => path.replace(/^\/live-ws/, ''),
      },
      '^/media/tingshu/': {
        target: 'http://127.0.0.1:19000',
        changeOrigin: true,
        rewrite: path => path.replace(/^\/media/, ''),
      },
    },
  },
  build: { sourcemap: false },
});
