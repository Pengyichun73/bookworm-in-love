<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { user } from '../api';
import { useAuthStore } from '../stores/auth';
type Connection = { family: string; clientId: string; scopes: string[]; createdAt?: string };
type ApiKey = { id: string; name: string; prefix: string; scopes: string[]; createdAt?: string };
const scopeOptions = [
  ['catalog:read', '公开目录'],
  ['lyrics:read_published', '已发布字幕'],
  ['recommendations:personalize', '个人推荐'],
  ['library:read_self', '我的书架与收藏'],
  ['history:read_self', '收听与会话记录'],
  ['community:read_public', '公开评论'],
  ['playback:read_self', '播放进度'],
  ['profile:read_self', '个人资料'],
  ['assistant:messages_read', '助手消息'],
  ['library:write', '收藏与书架修改'],
  ['community:write', '评论修改'],
  ['playback:write_self', '播放进度修改'],
  ['assistant:history_delete', '删除助手会话'],
  ['recommendations:refresh', '刷新推荐'],
  ['creator:read_own', '我的作品'],
  ['creator:metadata_write', '作品资料修改'],
  ['creator:subtitle_submit', '提交字幕']
] as const;
const router = useRouter();
const auth = useAuthStore();
const loading = ref(true);
const error = ref('');
const connections = ref<Connection[]>([]);
const keys = ref<ApiKey[]>([]);
const keyName = ref('Magpie');
const selectedScopes = ref<string[]>(['catalog:read']);
const createdSecret = ref('');
async function load() {
  loading.value = true; error.value = '';
  try {
    const [connectionResult, keyResult] = await Promise.all([user.getMcpConnections(), user.getMcpKeys()]);
    connections.value = connectionResult.data;
    keys.value = keyResult.data;
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '无法读取连接。'; }
  finally { loading.value = false; }
}
function toggleScope(scope: string) {
  selectedScopes.value = selectedScopes.value.includes(scope)
    ? selectedScopes.value.filter(item => item !== scope)
    : [...selectedScopes.value, scope];
}
async function createKey() {
  error.value = '';
  createdSecret.value = '';
  try {
    createdSecret.value = (await user.createMcpKey(keyName.value.trim(), selectedScopes.value)).data.secret;
    await load();
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '无法创建 API 密钥。'; }
}
async function revokeKey(keyId: string) {
  if (!confirm('撤销这把 API 密钥？已配置的客户端会立即失效。')) return;
  await user.revokeMcpKey(keyId);
  await load();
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
      <h1>MCP API 密钥</h1>
      <p>创建密钥时勾选权限。客户端固定连接 <code>https://mcp.takagihub.online/mcp</code>，请求头使用 <code>Authorization: Bearer 密钥</code>。完整密钥只显示一次。金额、审核、上传和发布不在可选权限中。</p>
      <form v-if="auth.isAuthenticated" @submit.prevent="createKey">
        <label>名称<input v-model="keyName" maxlength="40" required></label>
        <div>
          <label v-for="[scope, label] in scopeOptions" :key="scope"><input type="checkbox" :checked="selectedScopes.includes(scope)" @change="toggleScope(scope)">{{ label }}</label>
        </div>
        <button type="submit">创建 API 密钥</button>
      </form>
      <p v-if="createdSecret">请立即复制：<code>{{ createdSecret }}</code></p>
      <p v-if="loading">正在读取连接…</p>
      <p v-else-if="!auth.isAuthenticated">请先登录后再管理密钥。</p>
      <p v-else-if="error">{{ error }}</p>
      <p v-else-if="!keys.length">当前没有 API 密钥。</p>
      <article v-for="item in keys" :key="item.id">
        <h2>{{ item.name }}</h2>
        <p>{{ item.prefix }}… · {{ item.createdAt || '创建时间未记录' }}</p>
        <p>{{ item.scopes.join('、') }}</p>
        <button type="button" @click="revokeKey(item.id)">撤销此密钥</button>
      </article>
      <h2>旧的 OAuth 连接</h2>
      <article v-for="connection in connections" :key="connection.family">
        <h2>{{ connection.clientId }}</h2>
        <p>{{ connection.createdAt || '创建时间未记录' }}</p>
        <div>
          <button v-for="scope in connection.scopes" :key="scope" type="button" @click="revokeScope(connection, scope)">撤销 {{ scope }}</button>
        </div>
        <button type="button" @click="revoke(connection.family)">撤销此连接</button>
      </article>
      <button v-if="auth.isAuthenticated && connections.length" type="button" @click="revoke()">撤销全部 OAuth 连接</button>
      <button v-if="!auth.isAuthenticated" type="button" @click="router.push('/login?redirect=' + encodeURIComponent('/mcp/connections'))">前往登录</button>
    </section>
  </main>
</template>
<style scoped>
.mcp-connections { min-height: 100%; display: grid; place-items: center; padding: 32px 16px; background: #07080a; color: rgba(255,255,255,.92); }
section { width: min(760px, 100%); display: grid; gap: 14px; }
article, section { padding: 24px; border: 1px solid rgba(255,255,255,.08); border-radius: 24px; background: #121212; }
form, article, div { display: flex; flex-wrap: wrap; gap: 8px; }
form { flex-direction: column; align-items: flex-start; }
label { display: flex; gap: 8px; align-items: center; min-height: 36px; color: rgba(255,255,255,.78); }
input[type="text"], input:not([type]) { min-height: 40px; border: 1px solid rgba(255,255,255,.16); border-radius: 12px; padding: 0 12px; background: #07080a; color: inherit; }
h1, h2 { margin: 0; letter-spacing: -.03em; }
p, code { color: rgba(255,255,255,.68); line-height: 1.7; }
code { overflow-wrap: anywhere; }
button { min-height: 40px; border: 1px solid rgba(255,255,255,.16); border-radius: 999px; padding: 0 14px; background: transparent; color: inherit; font: inherit; }
</style>
