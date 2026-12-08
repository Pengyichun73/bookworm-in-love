<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { aiService } from '../api';
import type { AiChatRequest, AiChatResponse } from '../api/ai/interfaces';
import { isDemoMode } from '../config';
import { useContentStore } from '../stores/content';
import { usePlayerStore } from '../stores/player';
import { useAuthStore } from '../stores/auth';
import AppIcon from './AppIcon.vue';
import ContentSkeleton from './ContentSkeleton.vue';
import { useOverlay } from '../composables/useOverlay';
import OverlayBackdrop from './OverlayBackdrop.vue';
import AiAnswerText from './ai/AiAnswerText.vue';
import AiRankingCard from './ai/AiRankingCard.vue';
import AiEvidenceCards from './ai/AiEvidenceCards.vue';
import AiCitationList from './ai/AiCitationList.vue';
import AiQueryDetails from './ai/AiQueryDetails.vue';
import AiAnswerActions from './ai/AiAnswerActions.vue';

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
  pending?: boolean;
  stage?: string;
  cancelled?: boolean;
}

const route = useRoute();
const player = usePlayerStore();
const auth = useAuthStore();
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
let requestVersion = 0;
let conversationVersion = 0;
let requestController: AbortController | undefined;
const feedbackControllers = new Set<AbortController>();
const followAnswers = ref(true);
const contentRange = ref<'heard' | 'all'>('heard');
const manualBoundary = ref('');
const analysisTrack = computed(() => {
  const id = /^\/track\/\d+$/.test(route.path) ? Number(route.params.id) : player.album?.demo ? NaN : Number(player.chapter?.id);
  return Number.isSafeInteger(id) && id > 0 ? id : null;
});
const analysisPosition = computed(() => analysisTrack.value === Number(player.chapter?.id) && !player.album?.demo
  && Number.isFinite(player.position) && player.position >= 0 ? Math.floor(player.position * 1000) / 1000 : null);
const analysisNotice = ref('');
const contentToolsOpen = ref(false);
const prompts = ['当前排行榜第一个的专辑是什么', '有哪些热门创作者', '最近新增的专辑有哪些', '字幕如何上传'];
const dimensions = ['playStatNum', 'hotScore', 'subscribeStatNum', 'buyStatNum', 'commentStatNum'];
const contextLabel = computed(() => /^\/creator\/\d+$/.test(route.path) ? '将参考当前创作者的公开资料' : route.path === '/ranking' ? '将参考当前榜单分类与类型' : /^\/track\/\d+$/.test(route.path) ? '将参考当前声音的公开资料' : /^\/album\/\d+$/.test(route.path) ? '将参考当前专辑的公开资料' : '仅查询公开资料，不读取私人账号数据');
const statusLabel = { ok: '已取得公开资料', empty: '当前无匹配结果', unavailable: '数据暂不可用', clarification: '需要补充信息' };

function scrollToBottom() {
  void nextTick(() => { if (listEl.value && followAnswers.value) listEl.value.scrollTop = listEl.value.scrollHeight; });
}

function onScroll() {
  const element = listEl.value;
  if (element) followAnswers.value = element.scrollHeight - element.scrollTop - element.clientHeight < 48;
}

function togglePanel(value: boolean) {
  open.value = value;
  if (value) { followAnswers.value = true; scrollToBottom(); }
}

function cancelPending() {
  requestVersion++;
  requestController?.abort();
  requestController = undefined;
  sending.value = false;
  for (const message of messages.value) {
    if (!message.pending) continue;
    message.pending = false;
    message.cancelled = true;
    message.content = (message.content ? message.content + '\n\n' : '') + '已取消本次回答，已发出停止请求；已发生的模型调用可能仍计费。';
  }
}

function clearConversation() {
  conversationVersion++;
  cancelPending();
  feedbackControllers.forEach(controller => controller.abort());
  feedbackControllers.clear();
  messages.value = [];
  sessionId.value = newSession();
  input.value = '';
  contentRange.value = 'heard';
  manualBoundary.value = '';
  analysisNotice.value = '';
  contentToolsOpen.value = false;
}

function reset() {
  clearConversation();
  inputEl.value?.focus();
}

watch([() => auth.sessionRevision, () => auth.profile?.id, () => auth.token], clearConversation, { flush: 'sync' });
watch(open, value => { if (!value) cancelPending(); });
onBeforeUnmount(clearConversation);
watch(analysisTrack, () => { contentRange.value = 'heard'; manualBoundary.value = ''; analysisNotice.value = ''; });

function requestSession() { return { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined }; }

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

async function submitContent(mode: 'overview' | 'highlights' | 'question') {
  if (sending.value || !analysisTrack.value) return;
  analysisNotice.value = '';
  let question = mode === 'overview' ? '字幕概览' : mode === 'highlights' ? `精彩片段：${input.value.trim()}` : `原文问答：${input.value.trim()}`;
  if (mode === 'question' && !input.value.trim()) { analysisNotice.value = '请先输入要核对的具体问题、主题或词语。'; return; }
  if (contentRange.value === 'heard') {
    const value = manualBoundary.value.trim() || String(analysisPosition.value ?? '');
    if (!/^\d{1,9}(?:\.\d{1,3})?$/.test(value) || !Number.isFinite(Number(value)) || Number(value) < 0) {
      analysisNotice.value = '请填写明确的秒数上限；当前声音没有可用播放位置时，不会自动改为整段分析。'; return;
    }
    question = `仅使用结束时间不晚于 ${value} 秒的已审核字幕；${question}`;
  }
  if (question.length > 500) { analysisNotice.value = '加入时间范围后的问题超过 500 字，请缩短正文。'; return; }
  const request: AiChatRequest = { sessionId: sessionId.value, question, trackId: analysisTrack.value,
    analysisMode: mode === 'overview' ? 'summary' : mode === 'highlights' ? 'highlights' : 'question' };
  if (contentRange.value === 'heard') request.spoilerUntilMs = Math.floor(Number(manualBoundary.value.trim() || analysisPosition.value) * 1000);
  await submit(question, undefined, request);
}

async function submit(question = input.value.trim(), previous?: Message, explicitRequest?: AiChatRequest) {
  if (!question || sending.value) return;
  if (isDemoMode) {
    messages.value.push({ key: ++sequence, role: 'assistant', content: '当前为离线体验，公开资料助手尚未连接。' });
    return;
  }
  const request = previous?.request || explicitRequest || contextRequest(question);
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
  target.cancelled = false;
  target.pending = true;
  target.stage = 'retrieving';
  const version = ++requestVersion;
  const controller = new AbortController();
  requestController = controller;
  followAnswers.value = true;
  sending.value = true;
  scrollToBottom();
  try {
    const response = await aiService.stream(request, {
      delta: text => { if (version === requestVersion && !controller.signal.aborted) { target.content += text; scrollToBottom(); } },
      status: stage => { if (version === requestVersion) target.stage = stage; },
    }, { signal: controller.signal, session: requestSession() });
    if (version !== requestVersion || controller.signal.aborted) return;
    target.data = response.data;
    target.content = response.data.answer;
  } catch (failure) {
    if (version !== requestVersion || controller.signal.aborted) return;
    target.failed = true;
    target.content = (target.content ? target.content + '\n\n【回答未完成】' : '') + (failure instanceof Error ? failure.message : '暂时无法取得回复，请稍后重试。');
  } finally {
    if (version === requestVersion) {
      target.pending = false;
      requestController = undefined;
      sending.value = false;
      scrollToBottom();
      if (open.value) void nextTick(() => { if (overlay.top.value && version === requestVersion) inputEl.value?.focus(); });
    }
  }
}

function sendInput() {
  if (contentToolsOpen.value && analysisTrack.value) void submitContent('question');
  else void submit();
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault();
    sendInput();
  }
}

async function rate(message: Message, helpful: boolean, reason?: string) {
  if (!message.data?.traceId || message.feedback !== undefined || message.feedbackPending) return;
  const version = conversationVersion;
  const controller = new AbortController();
  feedbackControllers.add(controller);
  message.feedbackPending = true;
  message.notice = undefined;
  try {
    await aiService.feedback({ traceId: message.data.traceId, question: message.request?.question || '', answerDigest: message.content.slice(0, 200), helpful, reason }, { signal: controller.signal, session: requestSession() });
    if (version !== conversationVersion || controller.signal.aborted) return;
    message.feedback = helpful;
    message.notice = '反馈已提交';
  } catch { if (version === conversationVersion && !controller.signal.aborted) message.notice = '未能确认反馈是否提交，请稍后核对，避免立即重复提交。'; }
  finally { feedbackControllers.delete(controller); if (version === conversationVersion) message.feedbackPending = false; }
}

async function copyAnswer(message: Message) {
  const version = conversationVersion;
  try { await navigator.clipboard.writeText(message.content); if (version === conversationVersion) message.notice = '已复制回复'; }
  catch { if (version === conversationVersion) message.notice = '复制失败，请选中文字复制'; }
}
</script>

<template>
  <OverlayBackdrop :visible="open && overlay.modal.value && overlay.blocking.value" :layer="overlay.layer.value" />
  <button ref="launchEl" class="ai-fab" :aria-expanded="open" aria-controls="ai-support-panel" :aria-label="open ? '关闭公开资料助手' : '打开公开资料助手'" @click="togglePanel(!open)"><AppIcon :name="open ? 'X' : 'MessageCircle'" :size="22" /></button>
  <Transition name="ai-drawer">
    <section v-if="open" id="ai-support-panel" ref="panelEl" class="ai-panel" :style="overlay.style.value" role="dialog" :aria-modal="overlay.modal.value || undefined" aria-labelledby="ai-support-title">
      <header class="ai-header">
        <span class="ai-mark"><AppIcon name="MessageCircle" :size="20" /></span>
        <div class="ai-heading"><strong id="ai-support-title">公开资料助手</strong><small>排行榜 · 专辑资料 · 审核知识</small></div>
        <button class="icon-button" aria-label="新对话" title="新对话" :disabled="!messages.length" @click="reset"><AppIcon name="Plus" :size="18" /></button>
        <button class="icon-button" aria-label="关闭助手" @click="togglePanel(false)"><AppIcon name="X" :size="18" /></button>
      </header>
      <div ref="listEl" class="ai-messages" role="log" aria-label="对话记录" aria-live="polite" :aria-busy="sending" @scroll="onScroll">
        <div v-if="!messages.length" class="ai-welcome">
          <span class="eyebrow">从一个问题开始</span><h2>下一段好声音，<br />一起找找看。</h2><p>榜单会先查询实时接口；内容回答参考公开资料与已审核的知识。</p>
          <div class="ai-prompts"><button v-for="prompt in prompts" :key="prompt" :disabled="sending" @click="submit(prompt)">{{ prompt }}<AppIcon name="ArrowUpRight" :size="14" /></button></div>
        </div>
        <article v-for="message in messages" :key="message.key" class="ai-message" :class="message.role">
          <span class="ai-role">{{ message.role === 'user' ? '你' : '公开资料助手' }}</span>
          <AiAnswerText v-if="message.content" :content="message.content" :format-steps="message.role === 'assistant'" />
          <ContentSkeleton v-else-if="message.pending" variant="message" :label="message.stage === 'answering' ? '正在依据来源生成回答' : '正在查询公开资料'" />
          <span v-if="message.data?.queryStatus" class="ai-status" :class="message.data.queryStatus">{{ statusLabel[message.data.queryStatus] }}</span>
          <AiRankingCard v-if="message.data?.ranking" :ranking="message.data.ranking" />
          <AiEvidenceCards v-else-if="message.data?.businessEvidence?.length" :evidence="message.data.businessEvidence" :clarification="message.data.queryStatus === 'clarification'" />
          <AiCitationList v-if="message.data?.citations?.length" :citations="message.data.citations" />
          <AiQueryDetails v-if="message.data" :response="message.data" />
          <AiAnswerActions v-if="message.role === 'assistant' && message.content && !message.cancelled && !message.pending" :trace-id="message.data?.traceId" :feedback="message.feedback" :pending="message.feedbackPending" :retryable="message.failed || message.data?.queryStatus === 'unavailable'" :busy="sending" @copy="copyAnswer(message)" @feedback="(helpful, reason) => rate(message, helpful, reason)" @retry="submit(message.request?.question, message)" />
          <p v-if="message.notice" class="ai-notice" role="status">{{ message.notice }}</p>
        </article>
      </div>
      <form class="ai-composer" @submit.prevent="sendInput()">
        <small class="ai-context">{{ contextLabel }}</small>
        <details v-if="analysisTrack" :open="contentToolsOpen" class="ai-content-tools" @toggle="contentToolsOpen = ($event.target as HTMLDetailsElement).open"><summary>当前声音内容助手</summary><p>仅使用公开免费、已审核且音频版本匹配的字幕。语义摘要与亮点依据实际原文生成并附时间引用；模型不可用时明确降级，不伪造分析。展开时发送也使用下方范围，收起后恢复普通问答。</p><label>字幕范围<select v-model="contentRange" :disabled="sending"><option value="heard">限定结束时间，避免后续正文</option><option value="all">允许使用全部有效字幕</option></select></label><label v-if="contentRange === 'heard'">结束时间上限（秒）<input v-model="manualBoundary" :disabled="sending" type="text" inputmode="decimal" :placeholder="analysisPosition === null ? '请手动填写；不会自动扩大范围' : `留空使用当前进度 ${analysisPosition} 秒`" /></label><small v-if="contentRange === 'heard'">只使用在上限前完整结束的句子，跨越边界的句子会排除。手填时间是本次范围，不代表已验证收听进度。概览和亮点会按需调用模型，缓存与预算由后端控制。</small><div><button type="button" :disabled="sending" @click="submitContent('overview')">章节摘要</button><button type="button" :disabled="sending" @click="submitContent('highlights')">主题亮点</button><button type="button" :disabled="sending || !input.trim()" @click="submitContent('question')">问当前声音</button></div><p v-if="analysisNotice" role="status">{{ analysisNotice }}</p></details>
        <button v-if="sending" type="button" class="ai-cancel" @click="cancelPending">取消等待</button>
        <div class="ai-input"><textarea ref="inputEl" v-model="input" rows="2" maxlength="500" placeholder="问问榜首是谁，或了解一张专辑…" aria-label="输入客服问题" :disabled="sending" @keydown="onKeydown" /><button class="ai-send" type="submit" :disabled="sending || !input.trim()" :aria-label="sending ? '正在查询' : '发送问题'"><AppIcon :name="sending ? 'LoaderCircle' : 'ArrowUpRight'" :size="18" :class="{ spin: sending }" /></button></div>
        <div class="ai-input-meta"><span>Enter 发送 · Shift + Enter 换行</span><span>{{ input.length }}/500</span></div>
      </form>
    </section>
  </Transition>
</template>

<style scoped>
.ai-fab{position:fixed;right:26px;bottom:calc(var(--player) + 26px);width:52px;height:52px;border-radius:50%;background:var(--surface-elevated);color:var(--text);display:grid;place-items:center;border:1px solid var(--line);box-shadow:var(--shadow-card);z-index:130;transition:transform var(--dur-fast) var(--ease-spotify),background-color var(--dur-fast) var(--ease-spotify)}
.ai-fab:hover{transform:scale(1.04);background:var(--surface-hover)}
.ai-panel{position:fixed;right:26px;bottom:calc(var(--player) + 90px);width:440px;height:min(690px,calc(100dvh - var(--player) - 112px));display:flex;flex-direction:column;background:var(--surface-overlay);border:1px solid var(--line);border-radius:var(--radius-panel);box-shadow:var(--shadow-overlay);z-index:131;overflow:hidden;color:var(--text)}
.ai-header{display:flex;align-items:center;gap:10px;padding:17px 16px;border-bottom:1px solid var(--line);flex-shrink:0}
.ai-mark{display:grid;place-items:center;width:38px;height:38px;background:var(--accent-soft);color:var(--primary);border:1px solid var(--accent-line);border-radius:12px}
.ai-heading{flex:1}.ai-heading strong{font-size:14px}.ai-heading small{display:block;margin-top:5px;font-size:11px;color:var(--muted)}
.ai-messages{flex:1;min-height:0;overflow-y:auto;overscroll-behavior:contain;padding:20px 17px;display:flex;flex-direction:column;gap:20px}
.ai-welcome{padding:10px 4px}.ai-welcome .eyebrow{font-size:10px;color:var(--primary)}.ai-welcome h2{font-size:25px;line-height:1.5;font-weight:600;margin:12px 0}.ai-welcome>p{font-size:12px;line-height:1.9;color:var(--muted);max-width:320px}
.ai-prompts{display:grid;gap:8px;margin-top:22px}.ai-prompts button{display:flex;justify-content:space-between;align-items:center;text-align:left;gap:10px;border:1px solid var(--line);border-radius:10px;padding:12px;background:var(--raised);color:var(--text);font-size:12px}.ai-prompts button:hover{border-color:var(--primary)}
.ai-message{min-width:0;max-width:100%;flex-shrink:0}.ai-role{display:block;font-size:10px;color:var(--muted);margin-bottom:7px}.ai-message.user{align-self:flex-end;max-width:90%;border:1px solid var(--accent-line);background:var(--accent-soft);border-radius:14px 14px 3px 14px;padding:11px 14px}.ai-message.user .ai-role{color:var(--primary)}
.ai-status{display:inline-block;margin-top:10px;font-size:10px;color:var(--muted)}.ai-status.ok{color:var(--primary)}.ai-status.unavailable{color:var(--warning)}
.ai-cancel{font-size:11px;color:var(--primary);margin-bottom:9px;padding:5px 0}.ai-notice{color:var(--muted);font-size:10px;margin-top:8px;line-height:1.8}
.ai-content-tools{font-size:11px;color:var(--muted);margin:0 0 12px;max-height:210px;overflow:auto}.ai-content-tools summary{cursor:pointer;color:var(--text)}.ai-content-tools p,.ai-content-tools small{font-size:10px;line-height:1.8;display:block;margin-top:8px}.ai-content-tools label{display:block;font-size:10px;margin-top:9px}.ai-content-tools select,.ai-content-tools input{display:block;width:100%;margin-top:5px;padding:7px;border:1px solid var(--line);border-radius:7px;background:var(--input-bg);color:var(--text);font:inherit;font-size:11px;box-sizing:border-box}.ai-content-tools>div{display:flex;gap:8px;flex-wrap:wrap;margin-top:9px}.ai-content-tools button{font-size:10px;padding:5px 7px;border:1px solid var(--line);border-radius:7px;color:var(--primary)}.ai-content-tools button:disabled{opacity:.5}.ai-content-tools :is(input,select,summary):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.ai-composer{padding:12px 16px;border-top:1px solid var(--line);flex-shrink:0}.ai-context{display:block;color:var(--muted);font-size:10px;margin-bottom:9px}.ai-input{display:flex;align-items:flex-end;gap:8px;border:1px solid var(--line);border-radius:12px;background:var(--input-bg);padding:10px}.ai-input:focus-within{border-color:var(--focus-ring);outline:2px solid var(--focus-ring);outline-offset:3px}.ai-input textarea{resize:none;flex:1;min-width:0;max-height:100px;background:transparent;border:0;outline:none;color:var(--text);font:inherit;font-size:12px;line-height:1.8}.ai-send{display:grid;place-items:center;width:32px;height:32px;border-radius:9px;background:var(--primary);color:var(--on-primary);flex-shrink:0}.ai-send:disabled{opacity:.45;cursor:default}.ai-input-meta{display:flex;justify-content:space-between;font-size:9px;color:var(--muted);margin-top:8px}.ai-panel button:focus-visible,.ai-panel a:focus-visible,.ai-fab:focus-visible,.ai-details summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.ai-drawer-enter-active,.ai-drawer-leave-active{transition:opacity var(--motion-panel) var(--ease-out-expo),transform var(--motion-panel) var(--ease-out-expo);will-change:transform,opacity}.ai-drawer-enter-from,.ai-drawer-leave-to{opacity:0;transform:translate3d(16px,0,0)}.ai-drawer-leave-active{pointer-events:none}
@media(max-width:720px){.ai-panel{left:10px;right:10px;width:auto;bottom:calc(var(--player) + 66px);height:min(650px,calc(100dvh - var(--player) - 86px))}.ai-fab{right:14px;bottom:calc(var(--player) + 12px);width:44px;height:44px}.ai-messages{padding:16px 14px}.ai-heading small{font-size:10px}.ai-input-meta{font-size:8px}}
@media(prefers-reduced-motion:reduce){.ai-drawer-enter-active,.ai-drawer-leave-active,.ai-fab{transition:none}.spin{animation:none}}
</style>
