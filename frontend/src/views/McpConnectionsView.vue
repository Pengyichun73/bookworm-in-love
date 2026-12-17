<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { user } from '../api';
import { useAuthStore } from '../stores/auth';

type Connection = { family: string; clientId: string; scopes: string[]; createdAt?: string };
const router = useRouter();
const auth = useAuthStore();
const loading = ref(true);
const error = ref('');
const connections = ref<Connection[]>([]);

async function load() {
  loading.value = true; error.value = '';
  try { connections.value = (await user.getMcpConnections()).data; }
  catch (failure) { error.value = failure instanceof Error ? failure.message : '无法读取连接。'; }
  finally { loading.value = false; }
}
async function revoke(family?: string) {
  if (!confirm(family ? '撤销这一条 AI 连接？' : '撤销全部 AI 连接？')) return;
  await user.revokeMcpConnection(family);
  await load();
}
async function revokeScope(connection: Connection, scope: string) {
  if (!confirm(`撤销权限 ${scope}？`)) return;
  await user.revokeMcpScopes(connection.family, [scope]);
  await load();
}
onMounted(async () => { await auth.initialize(); if (auth.isAuthenticated) await load(); else loading.value = false; });
</script>

<template>
  <main class="mcp-connections">
    <section>
      <span class="eyebrow">MCP ACCESS</span>
      <h1>已连接的 AI 工具</h1>
      <p>可以撤销单个连接、一组权限或全部连接。金额、审核、上传和发布权限不会出现在这里。</p>
      <p v-if="loading">正在读取连接…</p>
      <p v-else-if="!auth.isAuthenticated">请先登录后再管理连接。</p>
      <p v-else-if="error">{{ error }}</p>
      <p v-else-if="!connections.length">当前没有有效连接。</p>
      <article v-for="connection in connections" :key="connection.family">
        <h2>{{ connection.clientId }}</h2>
        <p>{{ connection.createdAt || '创建时间未记录' }}</p>
        <div>
          <button v-for="scope in connection.scopes" :key="scope" type="button" @click="revokeScope(connection, scope)">撤销 {{ scope }}</button>
        </div>
        <button type="button" @click="revoke(connection.family)">撤销此连接</button>
      </article>
      <button v-if="auth.isAuthenticated && connections.length" type="button" @click="revoke()">撤销全部连接</button>
      <button v-if="!auth.isAuthenticated" type="button" @click="router.push('/login?redirect=' + encodeURIComponent('/mcp/connections'))">前往登录</button>
    </section>
  </main>
</template>

<style scoped>
.mcp-connections { min-height: 100%; display: grid; place-items: center; padding: 32px 16px; background: #07080a; color: rgba(255,255,255,.92); }
section { width: min(720px, 100%); display: grid; gap: 14px; }
article, section { padding: 24px; border: 1px solid rgba(255,255,255,.08); border-radius: 24px; background: #121212; }
h1, h2 { margin: 0; letter-spacing: -.03em; }
p { color: rgba(255,255,255,.68); line-height: 1.7; }
div, article { display: flex; flex-wrap: wrap; gap: 8px; }
button { min-height: 40px; border: 1px solid rgba(255,255,255,.16); border-radius: 999px; padding: 0 14px; background: transparent; color: inherit; font: inherit; }
</style>
