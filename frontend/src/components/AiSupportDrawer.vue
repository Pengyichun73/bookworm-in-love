<script setup lang="ts">
import { computed, nextTick, ref } from 'vue';
import { useRoute } from 'vue-router';
import { aiService } from '../api';
import type { AiChatRequest, AiChatResponse } from '../api/ai/interfaces';
import { isDemoMode } from '../config';
import { useContentStore } from '../stores/content';
import { usePlayerStore } from '../stores/player';
import AppIcon from './AppIcon.vue';
import ContentSkeleton from './ContentSkeleton.vue';
import { useOverlay } from '../composables/useOverlay';
import OverlayBackdrop from './OverlayBackdrop.vue';

interface Message {
  key: number;
  role: 'user' | 'assistant';
  content: string;
  data?: AiChatResponse;
  request?: AiChatRequest;
  failed?: boolean;
  feedback?: boolean;
  feedbackPending?: boolean;
  notice?: string;
}

const route = useRoute();
const player = usePlayerStore();
const content = useContentStore();
const open = ref(false);
const input = ref('');
const sending = ref(false);
const messages = ref<Message[]>([]);
const listEl = ref<HTMLElement>();
const inputEl = ref<HTMLTextAreaElement>();
const launchEl = ref<HTMLButtonElement>();
const panelEl = ref<HTMLElement>();
const overlay = useOverlay({ open: () => open.value, close: () => { open.value = false; }, panel: () => panelEl.value, trigger: () => launchEl.value, initialFocus: () => inputEl.value, modal: 'mobile', dismissOutside: false });
const newSession = () => `web-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
const sessionId = ref(newSession());
let sequence = 0;
const prompts = ['当前排行榜第一个的专辑是什么', '有哪些热门创作者', '最近新增的专辑有哪些', '字幕如何上传'];
const dimensions = ['playStatNum', 'hotScore', 'subscribeStatNum', 'buyStatNum', 'commentStatNum'];
const contextLabel = computed(() => /^\/creator\/\d+$/.test(route.path) ? '将参考当前创作者的公开资料' : route.path === '/ranking' ? '将参考当前榜单分类与类型' : /^\/track\/\d+$/.test(route.path) ? '将参考当前声音的公开资料' : /^\/album\/\d+$/.test(route.path) ? '将参考当前专辑的公开资料' : '仅查询公开资料，不读取私人账号数据');
const statusLabel = { ok: '已取得公开资料', empty: '当前无匹配结果', unavailable: '数据暂不可用', clarification: '需要补充信息' };
const toolLabel: Record<string, string> = { getPublicCategories: '公开分类', getRankingList: '排行榜接口', queryCatalog: '公开专辑目录', queryPublicCreators: '公开创作者目录' };

function scrollToBottom() {
  void nextTick(() => { if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight; });
}

function togglePanel(value: boolean) {
  open.value = value;
  if (value) scrollToBottom();
}

function reset() {
  if (sending.value) return;
  messages.value = [];
  sessionId.value = newSession();
  input.value = '';
  inputEl.value?.focus();
}

function contextRequest(question: string): AiChatRequest {
  const request: AiChatRequest = { sessionId: sessionId.value, question };
  if (/^\/creator\/\d+$/.test(route.path)) request.creatorId = Number(route.params.id);
  const trackPage = /^\/track\/\d+$/.test(route.path);
  if (trackPage) request.trackId = Number(route.params.id);
  const albumId = /^\/album\/\d+$/.test(route.path) ? Number(route.params.id) : !player.album?.demo ? Number(player.album?.id) : NaN;
  if (!trackPage && Number.isSafeInteger(albumId) && albumId > 0) {
    request.albumId = albumId;
    if (!player.album?.demo && Number(player.album?.id) === albumId && player.chapter) request.trackId = Number(player.chapter.id);
  }
  if (route.path === '/ranking') {
    const category = Number(route.query.category || content.categoryOptions[0]?.id);
    if (Number.isSafeInteger(category) && category > 0) request.rankingCategoryId = category;
    request.rankingDimension = dimensions.includes(String(route.query.dimension)) ? String(route.query.dimension) : 'playStatNum';
  }
  return request;
}

async function submit(question = input.value.trim(), previous?: Message) {
  if (!question || sending.value) return;
  if (isDemoMode) {
    messages.value.push({ key: ++sequence, role: 'assistant', content: '当前为离线体验，公开资料助手尚未连接。' });
    return;
  }
  const request = previous?.request || contextRequest(question);
  if (!previous) {
    messages.value.push({ key: ++sequence, role: 'user', content: question });
    input.value = '';
  }
  const reply: Message = previous || { key: ++sequence, role: 'assistant', content: '', request };
  if (!previous) messages.value.push(reply);
  const target = messages.value.find(item => item.key === reply.key)!;
  target.content = '';
  target.failed = false;
  target.data = undefined;
  target.notice = undefined;
  target.feedback = undefined;
  sending.value = true;
  scrollToBottom();
  try {
    const response = await aiService.chat(request);
    target.data = response.data;
    target.content = response.data.answer;
  } catch (failure) {
    target.failed = true;
    target.content = failure instanceof Error ? failure.message : '暂时无法取得回复，请稍后重试。';
  } finally {
    sending.value = false;
    scrollToBottom();
    if (open.value) void nextTick(() => { if (overlay.top.value) inputEl.value?.focus(); });
  }
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault();
    void submit();
  }
}

async function rate(message: Message, helpful: boolean) {
  if (!message.data?.traceId || message.feedback !== undefined || message.feedbackPending) return;
  message.feedbackPending = true;
  message.notice = undefined;
  try {
    await aiService.feedback({ traceId: message.data.traceId, question: message.request?.question || '', answerDigest: message.content.slice(0, 200), helpful });
    message.feedback = helpful;
    message.notice = '反馈已提交';
  } catch { message.notice = '反馈未提交，请重试'; }
  finally { message.feedbackPending = false; }
}

async function copyAnswer(message: Message) {
  try { await navigator.clipboard.writeText(message.content); message.notice = '已复制回复'; }
  catch { message.notice = '复制失败，请选中文字复制'; }
}

function albumPath(path: string) { return /^\/album\/\d+$/.test(path); }
function rankingPath(ranking: NonNullable<AiChatResponse['ranking']>) { return { path: '/ranking', query: { category: ranking.categoryId, dimension: ranking.dimension } }; }
function retrievedTime(value: string) { const date = new Date(value); return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false }); }
function metricLabel(dimension: string) { return ({ playStatNum: '播放', subscribeStatNum: '订阅', buyStatNum: '购买', commentStatNum: '评论' } as Record<string, string>)[dimension] || '指标'; }
</script>

<template>
  <OverlayBackdrop :visible="open && overlay.modal.value && overlay.blocking.value" :layer="overlay.layer.value" />
  <button ref="launchEl" class="ai-fab" :aria-expanded="open" aria-controls="ai-support-panel" :aria-label="open ? '关闭公开资料助手' : '打开公开资料助手'" @click="togglePanel(!open)"><AppIcon :name="open ? 'X' : 'MessageCircle'" :size="22" /></button>
  <Transition name="ai-drawer">
    <section v-if="open" id="ai-support-panel" ref="panelEl" class="ai-panel" :style="overlay.style.value" role="dialog" :aria-modal="overlay.modal.value || undefined" aria-labelledby="ai-support-title">
      <header class="ai-header">
        <span class="ai-mark"><AppIcon name="MessageCircle" :size="20" /></span>
        <div class="ai-heading"><strong id="ai-support-title">公开资料助手</strong><small>排行榜 · 专辑资料 · 审核知识</small></div>
        <button class="icon-button" aria-label="新对话" title="新对话" :disabled="sending || !messages.length" @click="reset"><AppIcon name="Plus" :size="18" /></button>
        <button class="icon-button" aria-label="关闭助手" @click="togglePanel(false)"><AppIcon name="X" :size="18" /></button>
      </header>
      <div ref="listEl" class="ai-messages" role="log" aria-label="对话记录" aria-live="polite" :aria-busy="sending">
        <div v-if="!messages.length" class="ai-welcome">
          <span class="eyebrow">从一个问题开始</span><h2>下一段好声音，<br />一起找找看。</h2><p>榜单会先查询实时接口；内容回答参考公开资料与已审核的知识。</p>
          <div class="ai-prompts"><button v-for="prompt in prompts" :key="prompt" :disabled="sending" @click="submit(prompt)">{{ prompt }}<AppIcon name="ArrowUpRight" :size="14" /></button></div>
        </div>
        <article v-for="message in messages" :key="message.key" class="ai-message" :class="message.role">
          <span class="ai-role">{{ message.role === 'user' ? '你' : '公开资料助手' }}</span>
          <p v-if="message.content" class="ai-content">{{ message.content }}</p>
          <ContentSkeleton v-else variant="message" label="正在查询公开资料" />
          <span v-if="message.data?.queryStatus" class="ai-status" :class="message.data.queryStatus">{{ statusLabel[message.data.queryStatus] }}</span>
          <section v-if="message.data?.ranking" class="ai-ranking" aria-label="排行榜查询结果">
            <div class="ai-ranking-heading"><strong>{{ message.data.ranking.categoryName }} · {{ message.data.ranking.dimensionLabel }}</strong><RouterLink :to="rankingPath(message.data.ranking)">查看榜单<AppIcon name="ArrowUpRight" :size="12" /></RouterLink></div>
            <small>查询于 {{ retrievedTime(message.data.ranking.retrievedAt) }}</small>
            <p v-if="message.data.ranking.defaultCategory" class="ai-scope">未指定分类，本次使用默认分类：{{ message.data.ranking.categoryName }}</p>
            <ol v-if="message.data.ranking.entries.length" class="ai-ranking-list">
              <li v-for="entry in message.data.ranking.entries" :key="entry.albumId"><span class="ai-rank">{{ String(entry.rank).padStart(2, '0') }}</span><div><RouterLink v-if="albumPath(entry.path)" :to="entry.path">{{ entry.title }}</RouterLink><strong v-else>{{ entry.title }}</strong><small v-if="entry.creator">{{ entry.creator }}</small><small v-if="entry.value != null">{{ metricLabel(message.data.ranking.dimension) }} {{ entry.value.toLocaleString('zh-CN') }}</small></div></li>
            </ol>
          </section>
          <div v-else-if="message.data?.businessEvidence?.some(item => /^(?:\/creator\/\d+|\/album\/\d+)$/.test(item.path))" class="ai-sources"><template v-for="item in message.data.businessEvidence" :key="`${item.source}-${item.path}`"><RouterLink v-if="/^(?:\/creator\/\d+|\/album\/\d+)$/.test(item.path)" :to="item.path"><AppIcon v-if="item.source === 'creator'" name="User" :size="13" />{{ item.title }}<AppIcon name="ArrowUpRight" :size="12" /></RouterLink></template></div>
          <details v-if="message.data?.citations?.length" class="ai-details"><summary>参考知识 · {{ message.data.citations.length }} 条</summary><div v-for="(citation, index) in message.data.citations" :key="index" class="ai-citation"><strong>{{ citation.title || '知识片段' }}</strong><p>{{ citation.snippet }}</p><button v-if="citation.trackId && Number(player.chapter?.id) === citation.trackId && citation.startMs != null" @click="player.seek(citation.startMs / 1000)">定位到 {{ Math.floor(citation.startMs / 1000) }} 秒</button></div></details>
          <details v-if="message.data?.traceId" class="ai-details"><summary>查询详情</summary><p>{{ message.data.answerMode === 'business' ? '业务接口直接查询' : '公开知识检索' }}<template v-if="message.data.latencyMs != null"> · {{ (message.data.latencyMs / 1000).toFixed(1) }} 秒</template></p><p v-if="message.data.toolsUsed?.length">数据源：{{ message.data.toolsUsed.map(tool => toolLabel[tool] || tool).join('、') }}</p><p class="ai-trace">追踪编号：{{ message.data.traceId }}</p></details>
          <div v-if="message.role === 'assistant' && message.content" class="ai-actions"><button @click="copyAnswer(message)">复制</button><template v-if="message.data?.traceId"><button :disabled="message.feedback !== undefined || message.feedbackPending" @click="rate(message, true)">{{ message.feedback === true ? '已反馈有帮助' : '有帮助' }}</button><button :disabled="message.feedback !== undefined || message.feedbackPending" @click="rate(message, false)">{{ message.feedback === false ? '已反馈待改进' : '待改进' }}</button></template><button v-if="message.failed || message.data?.queryStatus === 'unavailable'" :disabled="sending" @click="submit(message.request?.question, message)">重新查询</button></div>
          <p v-if="message.notice" class="ai-notice" role="status">{{ message.notice }}</p>
        </article>
      </div>
      <form class="ai-composer" @submit.prevent="submit()">
        <small class="ai-context">{{ contextLabel }}</small>
        <div class="ai-input"><textarea ref="inputEl" v-model="input" rows="2" maxlength="500" placeholder="问问榜首是谁，或了解一张专辑…" aria-label="输入客服问题" :disabled="sending" @keydown="onKeydown" /><button class="ai-send" type="submit" :disabled="sending || !input.trim()" :aria-label="sending ? '正在查询' : '发送问题'"><AppIcon :name="sending ? 'LoaderCircle' : 'ArrowUpRight'" :size="18" :class="{ spin: sending }" /></button></div>
        <div class="ai-input-meta"><span>Enter 发送 · Shift + Enter 换行</span><span>{{ input.length }}/500</span></div>
      </form>
    </section>
  </Transition>
</template>

<style scoped>
.ai-fab{position:fixed;right:26px;bottom:calc(var(--player) + 26px);width:52px;height:52px;border-radius:50%;background:var(--primary);color:var(--on-primary);display:grid;place-items:center;box-shadow:0 8px 28px #0005;z-index:130;transition:transform .18s}
.ai-fab:hover{transform:translateY(-2px)}
.ai-panel{position:fixed;right:26px;bottom:calc(var(--player) + 90px);width:440px;height:min(690px,calc(100dvh - var(--player) - 112px));display:flex;flex-direction:column;background:var(--surface-overlay);border:1px solid var(--line);border-radius:var(--radius-panel);box-shadow:var(--shadow-overlay);z-index:131;overflow:hidden;color:var(--text)}
.ai-header{display:flex;align-items:center;gap:10px;padding:17px 16px;border-bottom:1px solid var(--line);flex-shrink:0}
.ai-mark{display:grid;place-items:center;width:38px;height:38px;background:var(--accent-soft);color:var(--primary);border:1px solid var(--accent-line);border-radius:12px}
.ai-heading{flex:1}.ai-heading strong{font-size:14px}.ai-heading small{display:block;margin-top:5px;font-size:11px;color:var(--muted)}
.ai-messages{flex:1;min-height:0;overflow-y:auto;overscroll-behavior:contain;padding:20px 17px;display:flex;flex-direction:column;gap:20px}
.ai-welcome{padding:10px 4px}.ai-welcome .eyebrow{font-size:10px;color:var(--primary)}.ai-welcome h2{font-size:25px;line-height:1.5;font-weight:600;margin:12px 0}.ai-welcome>p{font-size:12px;line-height:1.9;color:var(--muted);max-width:320px}
.ai-prompts{display:grid;gap:8px;margin-top:22px}.ai-prompts button{display:flex;justify-content:space-between;align-items:center;text-align:left;gap:10px;border:1px solid var(--line);border-radius:10px;padding:12px;background:var(--raised);color:var(--text);font-size:12px}.ai-prompts button:hover{border-color:var(--primary)}
.ai-message{min-width:0;max-width:100%;flex-shrink:0}.ai-role{display:block;font-size:10px;color:var(--muted);margin-bottom:7px}.ai-message.user{align-self:flex-end;max-width:90%;border:1px solid var(--accent-line);background:var(--accent-soft);border-radius:14px 14px 3px 14px;padding:11px 14px}.ai-message.user .ai-role{color:var(--primary)}
.ai-content{font-size:13px;line-height:1.9;white-space:pre-wrap;overflow-wrap:anywhere;margin:0}
.ai-status{display:inline-block;margin-top:10px;font-size:10px;color:var(--muted)}.ai-status.ok{color:var(--primary)}.ai-status.unavailable{color:var(--warning)}
.ai-ranking{border:1px solid var(--line);border-radius:12px;padding:13px;margin-top:10px;background:var(--raised)}.ai-ranking-heading{display:flex;align-items:center;justify-content:space-between;gap:10px;font-size:12px}.ai-ranking-heading a{display:flex;align-items:center;gap:3px;font-size:10px;color:var(--primary);white-space:nowrap}.ai-ranking>small{display:block;font-size:10px;color:var(--muted);margin-top:7px}.ai-scope{font-size:10px;color:var(--muted);line-height:1.7;margin:8px 0 0}
.ai-ranking-list{list-style:none;padding:0;margin:10px 0 0;display:grid;gap:10px}.ai-ranking-list li{display:flex;align-items:flex-start;gap:10px;border-top:1px solid var(--line);padding-top:10px}.ai-rank{font-size:19px;font-variant-numeric:tabular-nums;font-weight:600;color:var(--primary);line-height:1.4}.ai-ranking-list li>div{min-width:0}.ai-ranking-list a,.ai-ranking-list strong{font-size:12px;line-height:1.7;overflow-wrap:anywhere}.ai-ranking-list small{display:block;font-size:10px;color:var(--muted);margin-top:4px}.ai-ranking-list a:hover{text-decoration:underline}
.ai-sources{display:flex;gap:6px;flex-wrap:wrap;margin-top:10px}.ai-sources a{display:flex;align-items:center;gap:4px;padding:6px 8px;font-size:11px;border:1px solid var(--line);border-radius:7px;color:var(--primary)}
.ai-details{margin-top:10px;font-size:11px;color:var(--muted)}.ai-details summary{cursor:pointer}.ai-details p{margin:7px 0 0;line-height:1.8}.ai-trace{font-size:10px;overflow-wrap:anywhere}.ai-citation{padding:10px 0;border-bottom:1px solid var(--line)}.ai-citation button{color:var(--primary);margin-top:7px}
.ai-actions{display:flex;flex-wrap:wrap;gap:14px;margin-top:12px}.ai-actions button{font-size:10px;color:var(--muted)}.ai-actions button:hover{color:var(--primary)}.ai-actions button:disabled{opacity:.55;cursor:default}.ai-notice{color:var(--muted);font-size:10px;margin-top:8px}
.ai-composer{padding:12px 16px;border-top:1px solid var(--line);flex-shrink:0}.ai-context{display:block;color:var(--muted);font-size:10px;margin-bottom:9px}.ai-input{display:flex;align-items:flex-end;gap:8px;border:1px solid var(--line);border-radius:12px;background:var(--input-bg);padding:10px}.ai-input:focus-within{border-color:var(--focus-ring);outline:2px solid var(--focus-ring);outline-offset:3px}.ai-input textarea{resize:none;flex:1;min-width:0;max-height:100px;background:transparent;border:0;outline:none;color:var(--text);font:inherit;font-size:12px;line-height:1.8}.ai-send{display:grid;place-items:center;width:32px;height:32px;border-radius:9px;background:var(--primary);color:var(--on-primary);flex-shrink:0}.ai-send:disabled{opacity:.45;cursor:default}.ai-input-meta{display:flex;justify-content:space-between;font-size:9px;color:var(--muted);margin-top:8px}.ai-panel button:focus-visible,.ai-panel a:focus-visible,.ai-fab:focus-visible,.ai-details summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.ai-drawer-enter-active,.ai-drawer-leave-active{transition:opacity var(--motion-panel) var(--ease-out-expo),transform var(--motion-panel) var(--ease-out-expo);will-change:transform,opacity}.ai-drawer-enter-from,.ai-drawer-leave-to{opacity:0;transform:translate3d(16px,0,0)}.ai-drawer-leave-active{pointer-events:none}
@media(max-width:720px){.ai-panel{left:10px;right:10px;width:auto;bottom:calc(var(--player) + 66px);height:min(650px,calc(100dvh - var(--player) - 86px))}.ai-fab{right:14px;bottom:calc(var(--player) + 12px);width:44px;height:44px}.ai-messages{padding:16px 14px}.ai-heading small{font-size:10px}.ai-input-meta{font-size:8px}}
@media(prefers-reduced-motion:reduce){.ai-drawer-enter-active,.ai-drawer-leave-active,.ai-fab{transition:none}.spin{animation:none}}
</style>
