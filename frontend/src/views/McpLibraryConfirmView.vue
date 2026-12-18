<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { user } from '../api';
import { useAuthStore } from '../stores/auth';
import AppIcon from '../components/AppIcon.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';

const route = useRoute();
const auth = useAuthStore();
const loading = ref(true);
const submitting = ref(false);
const error = ref('');
const done = ref(false);
const acknowledged = ref(false);
const uncertain = ref(false);
const preview = ref<Record<string, unknown>>({});
const previewId = computed(() => typeof route.query.preview === 'string' ? route.query.preview : '');
const loginTarget = computed(() => `/login?redirect=${encodeURIComponent(route.fullPath)}`);
const dangerous = computed(() => ['delete_my_comment', 'delete_ai_session'].includes(String(preview.value.action)));
const fields: Record<string, string> = { title: '内容名称', trackId: '声音编号', albumId: '专辑编号', shelfId: '目标书架', collected: '收藏状态', subscribed: '订阅状态', present: '收录状态', liked: '点赞状态', positionSeconds: '保存进度（秒）', content: '评论内容', score: '评分', introduction: '简介', sourceName: '字幕来源', characters: '字幕字符数', currentTracks: '当前推荐曲目' };
const details = computed(() => Object.entries(fields).flatMap(([key, label]) => {
  const value = preview.value[key];
  if (value === undefined || value === null || value === '') return [];
  return [{ label, value: typeof value === 'boolean' ? value ? '是' : '否' : Array.isArray(value) ? value.join('、') : String(value) }];
}));
const afterLabel = computed(() => dangerous.value ? '删除指定内容，且不可恢复' : String(preview.value.operation || '执行这一项变更'));
const beforeLabel = computed(() => String(preview.value.previousTitle || `指定的${preview.value.target || '账号内容'}`));
let generation = 0;
async function load() {
  const request = ++generation;
  loading.value = true; preview.value = {}; done.value = false; error.value = ''; acknowledged.value = false; uncertain.value = false;
  await auth.initialize();
  if (request !== generation) return;
  if (!previewId.value || !auth.isAuthenticated) { loading.value = false; return; }
  try { const result = await user.getMcpLibraryPreview(previewId.value); if (request === generation) preview.value = result.data; }
  catch (failure) { if (request === generation) error.value = failure instanceof Error ? failure.message : '无法读取这次修改。'; }
  finally { if (request === generation) loading.value = false; }
}
watch([previewId, () => auth.sessionRevision], () => { void load(); }, { immediate: true });
async function approve() {
  if (!previewId.value || submitting.value || loading.value || done.value || error.value || uncertain.value || dangerous.value && !acknowledged.value) return;
  const request = generation;
  submitting.value = true;
  try {
    const result = await user.approveMcpLibraryPreview(previewId.value);
    if (request !== generation) return;
    preview.value = { ...preview.value, ...result.data }; done.value = true;
  } catch (failure) {
    if (request === generation) { error.value = failure instanceof Error ? failure.message : '执行结果暂时无法确认。'; uncertain.value = true; }
  } finally { submitting.value = false; }
}
</script>

<template>
  <main class="mcp-confirm">
    <section class="confirm-card" :class="{ dangerous }" :aria-busy="loading || submitting" aria-labelledby="confirm-title">
      <header><span class="confirm-icon"><AppIcon :name="done ? 'Check' : dangerous ? 'CircleAlert' : 'ShieldCheck'" :size="25" /></span><span class="eyebrow">由你确认，由你掌控</span><h1 id="confirm-title">{{ done ? '这一项操作已执行' : '确认这一项账号操作' }}</h1><p>AI 模型不能代替你确认</p></header>
      <ContentSkeleton v-if="loading" variant="rows" :count="3" label="正在读取确认内容" />
      <p v-else-if="!previewId" class="confirm-error" role="alert">确认链接无效，请从客户端重新发起。</p>
      <template v-else-if="!auth.isAuthenticated"><p>请先登录发起这次修改的恋上听书账号。</p><RouterLink class="primary-button" :to="loginTarget">前往登录</RouterLink></template>
      <template v-else>
        <template v-if="Object.keys(preview).length">
          <div class="request-meta"><span>发起客户端<strong>当前接口未提供客户端名称</strong></span><span>确认有效期<strong class="expiry">创建后 10:00 内</strong></span></div>
          <p class="expiry-note">到期时间由服务器校验；当前接口未返回剩余时间，不显示推算倒计时。</p>
          <h2>{{ preview.operation }}<template v-if="preview.title"> · {{ preview.title }}</template></h2>
          <div class="change-comparison"><article><small>{{ done ? '执行前' : '变更前' }}</small><strong>{{ beforeLabel }}</strong><p>{{ preview.currentTracks ? '当前推荐曲目见下方明细' : '接口未返回完整变更前快照' }}</p></article><AppIcon class="comparison-arrow" name="ArrowRight" :size="18" /><article :class="{ 'danger-target': dangerous }"><small>{{ done ? '已执行' : '确认后' }}</small><strong>{{ afterLabel }}</strong><p>{{ preview.previousTitle ? preview.title : '仅处理本次确认编号对应的操作' }}</p></article></div>
          <dl v-if="details.length" class="change-details"><div v-for="item in details" :key="item.label"><dt>{{ item.label }}</dt><dd>{{ item.value }}</dd></div></dl>
          <p class="confirm-warning"><AppIcon :name="dangerous ? 'CircleAlert' : 'Lock'" :size="17" /><span>{{ preview.warning || '请核对目标及变更内容，确认后才会执行。' }}</span></p>
          <label v-if="dangerous && !done" class="danger-ack"><input v-model="acknowledged" type="checkbox" :disabled="submitting" />我已核对目标，知晓删除后无法恢复</label>
          <p v-if="done" class="done-notice" role="status">已执行。{{ preview.changed === false ? '目标状态没有变化。' : '请返回原客户端查看结果。' }}</p>
          <button v-else type="button" :class="dangerous ? 'btn-danger-solid' : 'primary-button'" :disabled="submitting || !!error || uncertain || dangerous && !acknowledged" @click="approve">{{ submitting ? '正在执行，请稍候…' : dangerous ? '确认不可逆删除' : '确认执行这一项' }}</button>
        </template>
        <p v-if="error" class="confirm-error" role="alert">{{ error }}{{ uncertain ? ' 请先到相应页面核对结果，不要重复确认。' : '' }}</p>
        <RouterLink class="return-link" to="/mcp/connections">返回 MCP 接入管理<AppIcon name="ArrowUpRight" :size="15" /></RouterLink>
      </template>
    </section>
  </main>
</template>

<style scoped>
.mcp-confirm{min-height:100%;display:grid;place-items:center;padding:24px 0;color:var(--text);font-variant-numeric:tabular-nums}.confirm-card{box-sizing:border-box;width:min(680px,100%);min-width:0;display:grid;gap:22px;padding:32px;border:1px solid var(--border-subtle);border-radius:20px;background:var(--surface-base)}.confirm-card>header{text-align:center;display:grid;justify-items:center;gap:12px}.confirm-icon{display:grid;place-items:center;width:54px;height:54px;background:var(--surface-elevated);border:1px solid var(--border-subtle);border-radius:16px;color:var(--primary)}.dangerous .confirm-icon{color:var(--danger)}h1{margin:0;font-size:clamp(25px,4cqi,32px);letter-spacing:-.04em}h2{font-size:17px;line-height:1.7;overflow-wrap:anywhere;margin:0}p{margin:0;color:var(--muted);font-size:13px;line-height:1.8}.request-meta{display:flex;flex-wrap:wrap;justify-content:space-between;gap:16px;padding-top:22px;border-top:1px solid var(--border-subtle)}.request-meta>span{display:grid;gap:6px;font-size:11px;color:var(--muted)}.request-meta strong{font-size:12px;color:var(--text);font-weight:500}.request-meta .expiry{font-variant-numeric:tabular-nums}.expiry-note{font-size:11px;margin-top:-10px}.change-comparison{display:grid;grid-template-columns:minmax(0,1fr) 18px minmax(0,1fr);align-items:center;gap:12px}.change-comparison article{align-self:stretch;min-width:0;padding:18px;border:1px solid var(--border-subtle);background:var(--surface-elevated);border-radius:10px}.change-comparison small{display:block;color:var(--muted);font-size:11px;margin-bottom:10px}.change-comparison strong{font-size:14px;line-height:1.7}.change-comparison p{font-size:11px;margin-top:8px}.comparison-arrow{color:var(--muted)}.change-comparison .danger-target{border-color:#e5484d66}.danger-target strong{color:#ff969a}.change-details{display:grid;gap:14px;margin:0;padding:18px;background:var(--surface-elevated);border-radius:10px}.change-details>div{display:grid;grid-template-columns:100px minmax(0,1fr);gap:12px;font-size:12px;line-height:1.8}.change-details dt{color:var(--muted)}.change-details dd{margin:0;white-space:pre-wrap;overflow-wrap:anywhere}.confirm-warning{display:flex;align-items:flex-start;gap:10px;padding:16px;border:1px solid var(--border-subtle);border-radius:10px;background:var(--surface-elevated)}.confirm-warning svg{flex-shrink:0;margin-top:3px}.dangerous .confirm-warning{border-color:#e5484d55;color:#ffb0b3;background:#e5484d0d}.danger-ack{display:flex;align-items:flex-start;gap:10px;font-size:12px;line-height:1.8}.danger-ack input{margin-top:4px;accent-color:var(--danger);flex-shrink:0}.confirm-card>button{width:100%;min-height:46px;justify-content:center}.confirm-card>button:disabled{opacity:.4;cursor:not-allowed}.confirm-error{color:#ffb0b3}.done-notice{color:#b9f4cd}.return-link{display:flex;justify-content:center;gap:7px;align-items:center;font-size:12px;color:var(--muted)}.confirm-card :is(button,a,input):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@container main-canvas (max-width:520px){.confirm-card{padding:24px 18px;gap:18px}.change-comparison{grid-template-columns:1fr}.comparison-arrow{transform:rotate(90deg);justify-self:center}.change-details>div{grid-template-columns:1fr;gap:3px}}
@media(prefers-reduced-motion:reduce){.confirm-card :is(button,a){transition:none}}
</style>
