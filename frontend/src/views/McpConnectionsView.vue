<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { user } from '../api';
import { useAuthStore } from '../stores/auth';
import AppIcon from '../components/AppIcon.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';

type Connection = { family: string; clientId: string; scopes: string[]; createdAt?: string };
type ApiKey = { id: string; name: string; prefix: string; scopes: string[]; createdAt?: string };
type Confirmation = { kind: 'key' | 'connection' | 'scope' | 'all'; id: string; scope?: string; title: string };
const scopeGroups = [
  { title: '公开只读', description: '查询公开内容，不读取个人数据。', items: [
    ['catalog:read', '公开目录'], ['lyrics:read_published', '已发布字幕'], ['community:read_public', '公开评论'],
  ] },
  { title: '个人收听与记忆', description: '仅访问当前账号已授权的数据。', items: [
    ['recommendations:personalize', '个人推荐'], ['library:read_self', '我的书架与收藏'], ['history:read_self', '收听与会话记录'],
    ['playback:read_self', '播放进度'], ['profile:read_self', '个人资料'], ['assistant:messages_read', '助手消息'], ['creator:read_own', '我的作品'],
  ] },
  { title: '需二次确认写入', description: '执行变更前，需要本人打开确认页同意。', items: [
    ['library:write', '收藏与书架修改'], ['community:write', '评论修改'], ['playback:write_self', '播放进度修改'],
  ] },
  { title: '高敏感与创作者写入', description: '不会随模板选中，请逐项决定是否授权。', items: [
    ['recommendations:refresh', '刷新推荐'], ['assistant:history_delete', '删除助手会话'],
    ['creator:metadata_write', '作品资料修改'], ['creator:subtitle_submit', '提交字幕'],
  ] },
] satisfies { title: string; description: string; items: [string, string][] }[];
const scopeOptions = scopeGroups.flatMap(group => group.items);
const sensitive = new Set(scopeGroups[3]!.items.map(item => item[0]));
const templates = [
  { name: '仅公开只读', scopes: ['catalog:read', 'lyrics:read_published', 'community:read_public'] },
  { name: '个人收听记忆', scopes: ['catalog:read', 'recommendations:personalize', 'history:read_self', 'playback:read_self', 'profile:read_self', 'assistant:messages_read'] },
  { name: '资料库互动', scopes: ['catalog:read', 'library:read_self', 'library:write', 'community:read_public', 'community:write'] },
  { name: '创作者只读', scopes: ['catalog:read', 'creator:read_own'] },
];
const auth = useAuthStore();
const loading = ref(true);
const creating = ref(false);
const mutating = ref(false);
const error = ref('');
const notice = ref('');
const connections = ref<Connection[]>([]);
const keys = ref<ApiKey[]>([]);
const keyName = ref('Magpie');
const selectedScopes = ref<string[]>(['catalog:read']);
const createdSecret = ref('');
const secretBanner = ref<HTMLElement>();
const confirmation = ref<Confirmation | null>(null);
const activeTemplate = computed(() => templates.find(item => item.scopes.length === selectedScopes.value.length && item.scopes.every(scope => selectedScopes.value.includes(scope)))?.name);
const scopeLabel = (scope: string) => scopeOptions.find(item => item[0] === scope)?.[1] || '其他已授权权限';
const configFor = (secret: string) => JSON.stringify({ mcpServers: { bookworm: { type: 'http', url: 'https://mcp.takagihub.online/mcp', headers: { Authorization: `Bearer ${secret}` } } } }, null, 2);
const configTemplate = configFor('<你的 API 密钥>');
let generation = 0;
let loadVersion = 0;
watch(() => auth.sessionRevision, () => {
  generation++; createdSecret.value = ''; keys.value = []; connections.value = []; confirmation.value = null;
  error.value = ''; notice.value = ''; creating.value = false; mutating.value = false;
  if (auth.isAuthenticated) void load(); else loading.value = false;
});
async function load() {
  const version = generation;
  const request = ++loadVersion;
  loading.value = true;
  try {
    const [connectionResult, keyResult] = await Promise.allSettled([user.getMcpConnections(), user.getMcpKeys()]);
    if (version !== generation || request !== loadVersion) return;
    if (keyResult.status === 'fulfilled') keys.value = keyResult.value.data;
    if (connectionResult.status === 'fulfilled') connections.value = connectionResult.value.data;
    if (keyResult.status === 'rejected' || connectionResult.status === 'rejected') error.value = '部分记录读取失败，请刷新核对。';
  } finally { if (version === generation && request === loadVersion) loading.value = false; }
}
function useTemplate(scopes: string[]) { selectedScopes.value = scopes.filter(scope => !sensitive.has(scope)); }
async function createKey() {
  if (creating.value || !keyName.value.trim() || !selectedScopes.value.length) return;
  const version = generation;
  creating.value = true; error.value = ''; notice.value = ''; createdSecret.value = '';
  try {
    const result = await user.createMcpKey(keyName.value.trim(), [...selectedScopes.value]);
    if (version !== generation) return;
    createdSecret.value = result.data.secret;
    await nextTick();
    if (version !== generation) return;
    secretBanner.value?.focus({ preventScroll: true });
    secretBanner.value?.scrollIntoView({ block: 'start', behavior: 'instant' });
    await load();
  } catch (failure) {
    if (version === generation) { error.value = `${failure instanceof Error ? failure.message : '创建未完成'} 请先刷新列表核对结果，避免重复创建。`; await load(); }
  } finally { if (version === generation) creating.value = false; }
}
async function copy(value: string, label: string) {
  const version = generation;
  try { await navigator.clipboard.writeText(value); if (version === generation) notice.value = `${label}已复制。`; }
  catch { if (version === generation) notice.value = '浏览器未允许复制，请手动选中复制。'; }
}
function ask(value: Confirmation) { confirmation.value = value; error.value = ''; }
async function applyRevocation() {
  const target = confirmation.value;
  if (!target || mutating.value) return;
  const version = generation;
  mutating.value = true; error.value = ''; notice.value = '';
  try {
    if (target.kind === 'key') await user.revokeMcpKey(target.id);
    else if (target.kind === 'scope' && target.scope) await user.revokeMcpScopes(target.id, [target.scope]);
    else await user.revokeMcpConnection(target.kind === 'all' ? undefined : target.id);
    if (version !== generation) return;
    confirmation.value = null; notice.value = '撤销已完成，后续请求将按新权限校验。';
    await load();
  } catch (failure) { if (version === generation) error.value = `${failure instanceof Error ? failure.message : '撤销未完成'} 请刷新列表核对。`; }
  finally { if (version === generation) mutating.value = false; }
}
function dateLabel(value?: string) { if (!value) return '创建时间未记录'; const date = new Date(value); return Number.isNaN(date.getTime()) ? '创建时间未记录' : date.toLocaleString('zh-CN'); }
onMounted(async () => { await auth.initialize(); if (auth.isAuthenticated) await load(); else loading.value = false; });
</script>

<template>
  <main class="mcp-connections">
    <header class="mcp-heading"><div><span class="eyebrow">连接，而不失去掌控</span><h1>MCP API 密钥</h1><p>让外部 AI 读取你选择的内容。每把密钥独立授权，随时撤销。</p></div><span class="access-tag"><AppIcon name="ShieldCheck" :size="16" />按权限访问</span></header>
    <p v-if="error" class="mcp-error" role="alert">{{ error }}</p>
    <p v-if="notice" class="mcp-notice" role="status">{{ notice }}</p>
    <section v-if="createdSecret" ref="secretBanner" class="secret-banner" tabindex="-1" aria-labelledby="secret-title">
      <div class="section-heading"><div><span class="eyebrow">仅此一次</span><h2 id="secret-title">请立即保存完整密钥</h2></div><button class="icon-button" aria-label="隐藏完整密钥" @click="createdSecret = ''"><AppIcon name="X" :size="18" /></button></div>
      <p>离开或刷新页面后将无法再次查看。请妥善保管，不要放入代码、截图或聊天记录。</p><code class="secret-value">{{ createdSecret }}</code>
      <div class="button-row"><button class="primary-button" @click="copy(createdSecret, 'Bearer 密钥')"><AppIcon name="Copy" :size="16" />复制 Bearer 密钥</button><button class="secondary-button" @click="copy(configFor(createdSecret), '完整 MCP JSON 配置')">复制完整 MCP JSON 配置</button></div>
    </section>
    <section v-if="!loading && !auth.isAuthenticated" class="mcp-card login-card"><AppIcon name="Lock" :size="28" /><h2>由你决定开放哪些权限</h2><p>登录后创建和管理属于你的 API 密钥。</p><RouterLink class="primary-button" to="/login?redirect=%2Fmcp%2Fconnections">前往登录</RouterLink></section>
    <div v-else class="mcp-workbench">
      <form class="mcp-card create-card" :aria-busy="creating" @submit.prevent="createKey">
        <div><span class="eyebrow">01 / 授权</span><h2>创建 API 密钥</h2><p>先选模板，再按需要微调。高敏感权限需手动勾选。</p></div>
        <fieldset :disabled="creating || !auth.isAuthenticated">
          <label class="key-name">密钥名称<input v-model="keyName" required maxlength="40" placeholder="例如：Magpie" autocomplete="off" /></label>
          <div class="template-grid"><button v-for="item in templates" :key="item.name" type="button" :aria-pressed="activeTemplate === item.name" @click="useTemplate(item.scopes)">{{ item.name }}</button></div>
          <section v-for="(group, index) in scopeGroups" :key="group.title" class="scope-group"><header><h3>{{ group.title }}</h3><span v-if="index === 3" class="risk-tag">谨慎授权</span></header><p>{{ group.description }}</p>
            <label v-for="[scope, label] in group.items" :key="scope" class="scope-option"><input v-model="selectedScopes" type="checkbox" :value="scope" /><span>{{ label }}</span><small v-if="sensitive.has(scope)" :class="{ destructive: scope === 'assistant:history_delete' }">{{ scope === 'assistant:history_delete' ? '不可恢复' : '敏感操作' }}</small></label>
          </section>
        </fieldset>
        <footer class="create-footer"><span>已选 {{ selectedScopes.length }} / {{ scopeOptions.length }} 项</span><button class="primary-button" :disabled="creating || !auth.isAuthenticated || !keyName.trim() || !selectedScopes.length">{{ creating ? '正在创建…' : '创建 API 密钥' }}<AppIcon name="ArrowRight" :size="17" /></button></footer>
        <p class="safety-note"><AppIcon name="ShieldCheck" :size="16" />不开放金额操作、认证审核和作品发布；字幕提交仍需现有审核。</p>
      </form>
      <aside class="mcp-records">
        <section class="mcp-card config-card"><span class="eyebrow">02 / 连接</span><h2>配置你的客户端</h2><p>使用固定地址，工具随密钥权限展示。</p><pre tabindex="0" aria-label="MCP JSON 配置模板">{{ configTemplate }}</pre><button class="secondary-button" @click="copy(configTemplate, '配置模板')"><AppIcon name="Copy" :size="15" />复制配置模板</button><small>将占位符替换为刚创建的完整密钥。</small></section>
        <section class="mcp-card"><div class="section-heading"><div><span class="eyebrow">03 / 管理</span><h2>已创建的密钥 <small>{{ keys.length }}</small></h2></div><button class="icon-button" :disabled="loading || mutating" aria-label="刷新密钥与连接" @click="error = ''; load()"><AppIcon name="RotateCcw" :size="17" /></button></div>
          <ContentSkeleton v-if="loading" variant="rows" :count="2" label="正在读取密钥" />
          <p v-else-if="!keys.length" class="empty-copy">还没有密钥。选择权限，连接你的第一个客户端。</p>
          <article v-for="item in keys" :key="item.id" class="key-card"><header><div><h3>{{ item.name }}</h3><small>{{ item.prefix }}… · {{ dateLabel(item.createdAt) }}</small></div><details class="key-menu" @keydown.esc="($event.currentTarget as HTMLDetailsElement).open = false"><summary :aria-label="`管理密钥 ${item.name}`"><AppIcon name="MoreHorizontal" :size="20" /></summary><div><button type="button" :disabled="mutating" @click="ask({ kind: 'key', id: item.id, title: `撤销密钥「${item.name}」？` })">撤销此密钥</button></div></details></header><div class="scope-tags"><span v-for="scope in item.scopes" :key="scope" :class="{ sensitive: sensitive.has(scope) }">{{ scopeLabel(scope) }}</span></div>
            <div v-if="confirmation?.kind === 'key' && confirmation.id === item.id" class="inline-confirm-bar"><strong>{{ confirmation.title }}</strong><p>使用它的客户端将失去访问权限。</p><div class="button-row"><button class="btn-danger-solid" :disabled="mutating" @click="applyRevocation">{{ mutating ? '正在撤销…' : '确认撤销' }}</button><button class="secondary-button" :disabled="mutating" @click="confirmation = null">取消</button></div></div>
          </article>
        </section>
        <details class="mcp-card legacy-connections"><summary>旧的 OAuth 连接 <span>{{ connections.length }}</span><AppIcon name="ChevronDown" :size="16" /></summary><p>仅管理历史授权；新的客户端请使用 API 密钥。</p>
          <article v-for="connection in connections" :key="connection.family" class="key-card"><h3>{{ connection.clientId }}</h3><small>{{ dateLabel(connection.createdAt) }}</small><div class="scope-tags"><button v-for="scope in connection.scopes" :key="scope" :disabled="mutating" :aria-label="`撤销 ${scopeLabel(scope)}`" @click="ask({ kind: 'scope', id: connection.family, scope, title: `撤销「${scopeLabel(scope)}」权限？` })">{{ scopeLabel(scope) }} ×</button></div><button class="btn-danger-ghost" :disabled="mutating" @click="ask({ kind: 'connection', id: connection.family, title: '撤销这一条 OAuth 连接？' })">撤销此连接</button>
            <div v-if="confirmation && ['scope', 'connection'].includes(confirmation.kind) && confirmation.id === connection.family" class="inline-confirm-bar"><strong>{{ confirmation.title }}</strong><div class="button-row"><button class="btn-danger-solid" :disabled="mutating" @click="applyRevocation">确认撤销</button><button class="secondary-button" :disabled="mutating" @click="confirmation = null">取消</button></div></div>
          </article><p v-if="!connections.length">当前没有旧的 OAuth 连接。</p><button v-else class="btn-danger-ghost" :disabled="mutating" @click="ask({ kind: 'all', id: '', title: '撤销全部旧 OAuth 连接？' })">撤销全部 OAuth 连接</button>
          <div v-if="confirmation?.kind === 'all'" class="inline-confirm-bar"><strong>{{ confirmation.title }}</strong><p>不会撤销上方独立创建的 API 密钥。</p><div class="button-row"><button class="btn-danger-solid" :disabled="mutating" @click="applyRevocation">确认撤销全部</button><button class="secondary-button" :disabled="mutating" @click="confirmation = null">取消</button></div></div>
        </details>
      </aside>
    </div>
  </main>
</template>

<style scoped>
.mcp-connections{min-width:0;color:var(--text);font-variant-numeric:tabular-nums;display:grid;gap:24px}.mcp-heading{display:flex;justify-content:space-between;align-items:center;gap:18px;flex-wrap:wrap}.mcp-heading h1{font-size:clamp(28px,4cqi,44px);letter-spacing:-.04em;margin:8px 0}.mcp-heading p,.mcp-card p,.secret-banner p{font-size:13px;color:var(--muted);line-height:1.75;margin:8px 0}.access-tag{display:inline-flex;align-items:center;gap:8px;font-size:12px;color:var(--muted)}.access-tag svg{color:var(--primary)}.mcp-workbench{display:grid;grid-template-columns:minmax(0,1fr);gap:20px;align-items:start}.mcp-card{min-width:0;padding:24px;border:1px solid var(--border-subtle);border-radius:16px;background:var(--surface-elevated)}.mcp-card h2,.secret-banner h2{font-size:21px;letter-spacing:-.03em;margin:6px 0}.mcp-card h2 small{color:var(--muted);font-size:13px;margin-left:6px}.mcp-records{display:grid;gap:20px;min-width:0}.create-card{display:grid;gap:22px}.create-card fieldset{border:0;padding:0;margin:0;min-width:0}.key-name{display:grid;gap:10px;font-size:13px}.key-name input{width:100%;box-sizing:border-box;min-height:44px;border:1px solid var(--border-subtle);border-radius:8px;padding:10px 12px;background:var(--surface-base);color:var(--text);font:inherit}.template-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px;margin:18px 0 24px}.template-grid button{padding:11px 8px;border:1px solid var(--border-subtle);border-radius:8px;background:var(--surface-base);font-size:12px;color:var(--muted)}.template-grid button:hover{background:var(--surface-hover)}.template-grid button[aria-pressed=true]{color:var(--text);border-color:var(--primary)}.scope-group{padding:18px 0;border-top:1px solid var(--border-subtle)}.scope-group header{display:flex;align-items:center;gap:10px}.scope-group h3{font-size:14px;margin:0}.scope-group>p{font-size:12px;margin:6px 0 10px}.scope-option{display:flex;align-items:center;gap:10px;min-height:40px;padding:4px 8px;border-radius:6px;font-size:13px;cursor:pointer}.scope-option:hover{background:var(--surface-hover)}.scope-option input{width:16px;height:16px;flex-shrink:0;accent-color:var(--primary)}.scope-option small,.risk-tag{font-size:10px;padding:3px 6px;border-radius:4px;color:#e2bd80;background:#e2bd8014}.scope-option small{margin-left:auto}.scope-option small.destructive{color:var(--danger);background:#e5484d14}.create-footer,.section-heading,.key-card header{display:flex;align-items:center;justify-content:space-between;gap:12px;margin:0}.create-footer{flex-wrap:wrap}.create-footer>span{font-size:12px;color:var(--muted)}.mcp-card .safety-note{display:flex;align-items:flex-start;gap:8px;font-size:11px;margin:0}.safety-note svg{flex-shrink:0;margin-top:3px}.config-card pre{padding:18px 14px;background:var(--surface-base);border-radius:8px;border:1px solid var(--border-subtle);font-size:11px;line-height:1.8;white-space:pre-wrap;overflow-wrap:anywhere;margin:16px 0}.config-card>small{display:block;color:var(--muted);font-size:11px;margin-top:10px}.key-card{padding:20px 0;border-top:1px solid var(--border-subtle);margin-top:16px;min-width:0}.key-card h3{font-size:15px;margin:0 0 6px;overflow-wrap:anywhere}.key-card small{font-size:11px;line-height:1.7;color:var(--muted);overflow-wrap:anywhere}.scope-tags{display:flex;flex-wrap:wrap;gap:6px;margin:12px 0}.scope-tags>span,.scope-tags>button{border:0;padding:4px 8px;border-radius:5px;background:var(--surface-base);font-size:11px;color:var(--muted);line-height:1.6}.scope-tags>.sensitive{color:#e2bd80}.scope-tags>button:hover{background:var(--surface-hover);color:var(--text)}.key-menu{position:relative;flex-shrink:0}.key-menu summary{display:grid;place-items:center;list-style:none;cursor:pointer;width:34px;height:34px;border-radius:50%}.key-menu summary::-webkit-details-marker{display:none}.key-menu[open] summary,.key-menu summary:hover{background:var(--surface-hover)}.key-menu>div{position:absolute;top:40px;right:0;z-index:2;min-width:140px;padding:5px;background:#242424;border:1px solid var(--border-subtle);border-radius:8px;box-shadow:0 8px 24px #0006}.key-menu button{padding:10px;width:100%;text-align:left;color:var(--danger);font-size:12px;border-radius:5px}.key-menu button:hover{background:#ffffff0a}.legacy-connections>summary{display:flex;align-items:center;gap:10px;font-size:14px;font-weight:600;cursor:pointer;list-style:none}.legacy-connections>summary::-webkit-details-marker{display:none}.legacy-connections>summary span{margin-left:auto;color:var(--muted);font-size:12px}.legacy-connections>p,.empty-copy{font-size:12px}.inline-confirm-bar p{margin:0;color:inherit;flex-basis:100%;font-size:12px}.button-row{display:flex;gap:10px;flex-wrap:wrap}.button-row .secondary-button{min-height:32px;font-size:12px}.secret-banner{padding:24px;border:1px solid #1ed76066;background:#152019;border-radius:16px;min-width:0}.secret-value{display:block;user-select:all;overflow-wrap:anywhere;background:#121212;border:1px solid var(--border-subtle);border-radius:8px;padding:16px;margin:16px 0;font-size:14px;line-height:1.8;color:#fff}.mcp-error,.mcp-notice{font-size:13px;line-height:1.7;padding:14px 18px;border-radius:8px;margin:0;background:var(--surface-elevated)}.mcp-error{color:#ffb0b3;border:1px solid #e5484d55}.mcp-notice{color:#b9f4cd;border:1px solid var(--border-subtle)}.login-card{display:grid;justify-items:start;gap:12px}.mcp-connections :is(button,a,input,summary,pre):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}.mcp-connections button:disabled{opacity:.45;cursor:not-allowed}.mcp-connections button:active:not(:disabled){transform:scale(.98)}
@container main-canvas (min-width:920px){.mcp-workbench{grid-template-columns:minmax(0,1.05fr) minmax(0,1fr)}}
@container main-canvas (max-width:520px){.mcp-card,.secret-banner{padding:20px 16px}.mcp-heading h1{font-size:30px}.create-footer .primary-button{width:100%}.scope-option{font-size:12px}.scope-option small{font-size:9px}}
@media(prefers-reduced-motion:reduce){.mcp-connections :is(button,a){transition:none}.mcp-connections button:active:not(:disabled){transform:none}}
</style>
