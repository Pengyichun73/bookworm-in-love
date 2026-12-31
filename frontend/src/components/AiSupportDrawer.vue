<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { aiService } from '../api';
import type { AiChatRequest, AiChatResponse, AiSessionSummary, MediaCard } from '../api/ai/interfaces';
import { patchCards, readCards } from '../api/ai/mediaCards';
import { AiStreamCancelled } from '../api/ai/ai';
import { useAiPanelResize } from '../composables/useAiPanelResize';
import { assistantOpen as open, assistantOwnsSidebar, hasTranscriptSidebar } from '../composables/useTranscriptSidebar';
import { readLocal, saveLocal } from '../utils/storage';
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
import { explainTopic, pageHelp, supportPage } from '../composables/usePageSupport';

interface Message {
  key: number;
  role: 'user' | 'assistant';
  content: string;
  data?: AiChatResponse;
  pendingCards?: MediaCard[];
  request?: AiChatRequest;
  failed?: boolean;
  feedback?: boolean;
  feedbackPending?: boolean;
  notice?: string;
  pending?: boolean;
  stage?: string;
  cancelled?: boolean;
  traceId?: string;
  turnId?: number;
  question?: string;
}

const route = useRoute();
const player = usePlayerStore();
const auth = useAuthStore();
const content = useContentStore();
const sharedWidth = matchMedia('(max-width: 1280px)');
function syncSidebar() {
  assistantOwnsSidebar.value = open.value && sharedWidth.matches;
  if (assistantOwnsSidebar.value) player.queueOpen = false;
  document.documentElement.classList.toggle('transcript-sidebar-open', hasTranscriptSidebar() && !assistantOwnsSidebar.value);
}
watch(open, visible => {
  if (visible) syncSidebar();
  else { pageHelp.value = null; void nextTick(syncSidebar); }
}, { flush: 'sync' });
sharedWidth.addEventListener('change', syncSidebar);
onBeforeUnmount(() => { sharedWidth.removeEventListener('change', syncSidebar); open.value = false; });
watch(() => player.queueOpen, visible => { if (visible && assistantOwnsSidebar.value) togglePanel(false); }, { flush: 'sync' });
const input = ref('');
const sending = ref(false);
const messages = ref<Message[]>([]);
const listEl = ref<HTMLElement>();
const inputEl = ref<HTMLTextAreaElement>();
const launchEl = ref<HTMLButtonElement>();
const panelEl = ref<HTMLElement>();
const panelSize = useAiPanelResize(panelEl);
const helpBack = ref<HTMLButtonElement>();
const helpTrigger = ref<HTMLElement>();
const help = computed(() => pageHelp.value && explainTopic(pageHelp.value.topic.value));
const historyOpen = ref(false);
const historyLoading = ref(false);
const historyError = ref('');
const remoteSessions = ref<AiSessionSummary[]>([]);
const drafts = reactive(new Map<string, { messages: Message[]; updatedAt: string }>());
const activeRequestSession = ref('');
const unread = ref(false);
const deleting = ref('');
const scope = computed(() => auth.token ? auth.profile?.id ? `user:${auth.profile.id}` : 'restoring' : 'guest');
const guestKey = 'bookworm.ai-conversations.v1:guest';
let archiveTimer: ReturnType<typeof setTimeout> | undefined;
let historyVersion = 0;
let historyController: AbortController | undefined;
let activeCredentials: ReturnType<typeof requestSession> | undefined;
let activeTrace = '';
let outputFrame = 0;
const sessionItems = computed(() => {
  const items = new Map(remoteSessions.value.map(item => [item.sessionId, item]));
  for (const [id, draft] of drafts) if (draft.messages.length) items.set(id, { sessionId: id, title: draft.messages.find(item => item.role === 'user')?.content.slice(0, 36) || '新对话', messageCount: draft.messages.length, lastStatus: 'completed', updatedAt: draft.updatedAt });
  return [...items.values()].sort((left, right) => Date.parse(right.updatedAt) - Date.parse(left.updatedAt));
});
const currentSending = computed(() => sending.value && activeRequestSession.value === sessionId.value);
watch(() => panelSize.width.value >= 660, wide => { historyOpen.value = wide; }, { immediate: true });
const overlay = useOverlay({ open: () => open.value, close: () => togglePanel(false), panel: () => panelEl.value, trigger: () => helpTrigger.value?.isConnected ? helpTrigger.value : launchEl.value, initialFocus: () => helpBack.value || inputEl.value, modal: 'mobile', dismissOutside: false });
const newSession = (): string => crypto.randomUUID();
const sessionId = ref(newSession());
let sequence = 0;
let requestVersion = 0;
let conversationVersion = 0;
let requestController: AbortController | undefined;
const feedbackControllers = new Set<AbortController>();
const followAnswers = ref(true);
const contentRange = ref<'heard' | 'all'>('heard');
const manualBoundary = ref('');
const pageKind = computed(() => /^\/(album|track|creator)\/[1-9]\d*$/.exec(route.path)?.[1] || (route.path === '/ranking' ? 'ranking' : ''));
const playingId = computed(() => !player.album?.demo && Number.isSafeInteger(Number(player.chapter?.id)) && Number(player.chapter?.id) > 0 ? Number(player.chapter!.id) : null);
const subject = ref<'page' | 'playing' | 'none'>('none');
const subjectTouched = ref(false);
function defaultSubject() {
  subjectTouched.value = false;
  subject.value = pageKind.value ? 'page' : playingId.value ? 'playing' : 'none';
}
watch(() => route.path, defaultSubject, { immediate: true, flush: 'sync' });
watch(playingId, id => {
  if (!id && subject.value === 'playing') {
    defaultSubject();
    return;
  }
  if (id && !pageKind.value && !subjectTouched.value && subject.value === 'none') subject.value = 'playing';
});
const pageLabel = computed(() => supportPage.value?.value?.path === route.path ? supportPage.value.value.title : String(route.meta.title || '当前页面'));
const analysisTrack = computed(() => subject.value === 'playing' ? playingId.value : subject.value === 'page' && pageKind.value === 'track' ? Number(route.params.id) : null);
const analysisPosition = computed(() => analysisTrack.value === Number(player.chapter?.id) && !player.album?.demo
  && Number.isFinite(player.position) && player.position >= 0 ? Math.floor(player.position * 1000) / 1000 : null);
const analysisNotice = ref('');
const contentToolsOpen = ref(false);
const prompts = ['当前排行榜第一个的专辑是什么', '有哪些热门创作者', '最近新增的专辑有哪些', '字幕如何上传'];
const dimensions = ['playStatNum', 'hotScore', 'subscribeStatNum', 'buyStatNum', 'commentStatNum'];
const statusLabel = { ok: '已取得公开资料', empty: '当前无匹配结果', unavailable: '数据暂不可用', clarification: '需要补充信息', refused: '已说明访问边界', generation_failed: '回答生成失败，已安全降级' };

function scrollToBottom() { void nextTick(() => { if (listEl.value) listEl.value.scrollTo({ top: listEl.value.scrollHeight, behavior: matchMedia('(prefers-reduced-motion:reduce)').matches ? 'auto' : 'smooth' }); }); }
function anchorTurn(turnId?: number) {
  if (!turnId || !open.value) return;
  void nextTick(() => {
    const root = listEl.value;
    const item = root?.querySelector<HTMLElement>(`[data-turn-id="${turnId}"]`);
    if (root && item) root.scrollTo({ top: root.scrollTop + item.getBoundingClientRect().top - root.getBoundingClientRect().top - 18, behavior: matchMedia('(prefers-reduced-motion:reduce)').matches ? 'auto' : 'smooth' });
  });
}

function onScroll() {
  const element = listEl.value;
  if (element) followAnswers.value = element.scrollHeight - element.scrollTop - element.clientHeight < 48;
}

function togglePanel(value: boolean) {
  open.value = value;
  if (!value) pageHelp.value = null;
  else helpTrigger.value = undefined;
  if (value) { unread.value = false; void loadSessions(); }
}
watch(pageHelp, entry => {
  if (!entry) return;
  helpTrigger.value = entry.trigger; open.value = true;
  void nextTick(() => helpBack.value?.focus({ preventScroll: true }));
});
watch([scope, () => auth.sessionRevision, () => route.fullPath], () => { pageHelp.value = null; }, { flush: 'sync' });

function cancelPending() {
  requestVersion++;
  requestController?.abort();
  if (activeTrace && activeCredentials) void aiService.cancel(activeTrace, activeRequestSession.value, activeCredentials).catch(() => {});
  requestController = undefined;
  sending.value = false;
  const pending = drafts.get(activeRequestSession.value)?.messages || messages.value;
  for (const message of pending) {
    if (!message.pending) continue;
    message.pending = false;
    message.cancelled = true;
    message.pendingCards = readCards(message.pendingCards);
    message.notice = '已停止本地输出；服务端停止与留存结果以历史记录为准，已发生的模型调用仍可能计费。';
  }
  activeTrace = ''; activeCredentials = undefined; persistGuest();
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
  historyVersion++; historyController?.abort(); historyLoading.value = false;
  rememberCurrent();
  sessionId.value = newSession(); messages.value = []; input.value = ''; analysisNotice.value = ''; deleting.value = '';
  inputEl.value?.focus();
}

function rememberCurrent() { if (messages.value.length) drafts.set(sessionId.value, { messages: messages.value, updatedAt: drafts.get(sessionId.value)?.updatedAt || new Date().toISOString() }); persistGuest(); }
function persistGuest(immediate = false) {
  if (scope.value !== 'guest') return;
  clearTimeout(archiveTimer);
  const write = () => {
    if (scope.value !== 'guest') return;
    const sanitize = (text: string) => text.replace(/\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+/g, '[已隐藏凭据]').replace(/((?:密码|验证码|密钥|token|api[_ -]?key)(?:是|为|[：:=]|\s)+)[^\s，,；;。]+/gi, '$1[已隐藏凭据]');
    const entries = [...drafts].sort((a, b) => Date.parse(b[1].updatedAt) - Date.parse(a[1].updatedAt)).slice(0, 20).map(([id, draft]) => ({ id, updatedAt: draft.updatedAt, messages: draft.messages.slice(-60).map(item => ({
      key: item.key, role: item.role, content: sanitize(item.content.slice(0, 20000)),
      data: item.data && { ...item.data, mediaCards: item.data.mediaCards?.map(card => ({ ...card, coverUrl: null, coverStatus: 'fallback' })) },
      request: item.request ? { ...item.request, question: sanitize(item.request.question) } : undefined,
      failed: item.failed, cancelled: item.cancelled || item.pending, turnId: item.turnId, traceId: item.traceId,
    })) }));
    if (!saveLocal(guestKey, entries)) historyError.value = '当前对话仅留在内存，浏览器未能保存游客历史。';
  };
  if (immediate) write(); else archiveTimer = setTimeout(write, 200);
}
async function loadSessions() {
  if (!auth.isAuthenticated || isDemoMode || scope.value === 'restoring') return;
  const version = conversationVersion;
  try { const response = await aiService.sessions({ session: requestSession() }); if (version === conversationVersion) { remoteSessions.value = response.data; historyError.value = ''; } }
  catch { if (version === conversationVersion) historyError.value = '会话列表暂时无法读取，当前对话仍保留在面板中。'; }
}
async function selectSession(id: string) {
  rememberCurrent(); deleting.value = ''; historyError.value = ''; historyController?.abort();
  const generation = ++historyVersion; const version = conversationVersion;
  sessionId.value = id; input.value = '';
  const local = drafts.get(id);
  const inFlight = sending.value && activeRequestSession.value === id;
  if (local && (!auth.isAuthenticated || inFlight || !local.messages.some(item => item.data) && !remoteSessions.value.some(item => item.sessionId === id))) { messages.value = local.messages; historyLoading.value = false; }
  else {
    messages.value = []; historyLoading.value = true;
    const controller = new AbortController(); historyController = controller;
    try {
      const response = await aiService.messages(id, { signal: controller.signal, session: requestSession() });
      if (version !== conversationVersion || generation !== historyVersion || controller.signal.aborted) return;
      const turns = new Map<string, { key: number; question: string }>();
      messages.value = response.data.map(item => {
        if (item.data) item.data.mediaCards = readCards(item.data.mediaCards);
        const key = ++sequence; if (item.role === 'user') turns.set(item.traceId, { key, question: item.content });
        return { key, role: item.role, content: item.content, traceId: item.traceId, turnId: turns.get(item.traceId)?.key, question: turns.get(item.traceId)?.question, cancelled: item.status === 'cancelled', failed: item.status === 'failed', notice: item.role === 'assistant' && item.status === 'failed' ? '这轮回答未完成，保留现有记录；你可以补充问题后重新提问。' : undefined, data: item.data && item.status === 'completed' ? { ...item.data, answer: item.content } as AiChatResponse : undefined };
      });
      drafts.set(id, { messages: messages.value, updatedAt: remoteSessions.value.find(item => item.sessionId === id)?.updatedAt || response.data.at(-1)?.createdAt || new Date().toISOString() });
    } catch { if (version === conversationVersion && generation === historyVersion && !controller.signal.aborted) historyError.value = '此会话暂时无法读取，未使用其他账号的记录替代。'; }
    finally { if (version === conversationVersion && generation === historyVersion) historyLoading.value = false; }
  }
  if (panelSize.width.value < 660) historyOpen.value = false;
  anchorTurn(messages.value.find(item => item.role === 'user')?.key);
}
async function removeSession(id: string) {
  if (sending.value && activeRequestSession.value === id) { historyError.value = '请先停止这段会话的生成，再删除。'; return; }
  const version = conversationVersion;
  try {
    if (auth.isAuthenticated && !isDemoMode) await aiService.removeSession(id, { session: requestSession() });
    if (version !== conversationVersion) return;
    drafts.delete(id); remoteSessions.value = remoteSessions.value.filter(item => item.sessionId !== id); deleting.value = '';
    if (sessionId.value === id) { historyVersion++; historyController?.abort(); historyLoading.value = false; sessionId.value = newSession(); messages.value = []; }
    persistGuest();
  } catch { if (version === conversationVersion) historyError.value = '删除结果未能确认，请重新读取记录后核对，不连续重复删除。'; }
}
function changeAccount() {
  clearTimeout(archiveTimer); historyController?.abort(); historyVersion++; clearConversation(); drafts.clear(); remoteSessions.value = []; historyError.value = ''; historyLoading.value = false; unread.value = false; deleting.value = '';
  if (scope.value === 'guest') {
    const saved = readLocal<unknown>(guestKey, []);
    if (Array.isArray(saved)) for (const entry of saved.slice(0, 20)) {
      if (!entry || typeof entry.id !== 'string' || !/^[a-zA-Z0-9_-]{1,100}$/.test(entry.id) || !Array.isArray(entry.messages)) continue;
      const restored: Message[] = entry.messages.filter((item: Message) => item && ['user', 'assistant'].includes(item.role) && typeof item.content === 'string').slice(-60);
      for (const item of restored) {
        sequence = Math.max(sequence, Number(item.key) || 0);
        item.pendingCards = undefined;
        if (item.data) item.data.mediaCards = readCards(item.data.mediaCards);
      }
      drafts.set(entry.id, { messages: restored, updatedAt: typeof entry.updatedAt === 'string' ? entry.updatedAt : new Date().toISOString() });
    }
  }
  if (open.value) void loadSessions();
}
watch([scope, () => auth.sessionRevision], changeAccount, { flush: 'sync', immediate: true });
onBeforeUnmount(() => { clearConversation(); persistGuest(true); historyController?.abort(); cancelAnimationFrame(outputFrame); });
watch(analysisTrack, () => { contentRange.value = 'heard'; manualBoundary.value = ''; analysisNotice.value = ''; });

function requestSession() { return { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined }; }

function resolveSubject(question: string): { target: typeof subject.value; error?: string } {
  const text = question.normalize('NFKC').replace(/[《“「"][^》”」"]*[》”」"]/gu, '');
  const playing = /(?:当前|现在)(?:(?:正在|在)?播放(?!列表)|(?:正在|在)?听|聆听)|正在播放(?!列表)|正在听|播放器[中里]?|今聴いている|現在再生中|\b(?:currently|now)\s+playing\b/iu.test(text);
  const page = /当前页面|本页|\bon\s+this\s+page\b/iu.test(text);
  if (playing && page) return { target: 'none', error: '问题同时指向播放器和当前页面，请分开提问或写明作品名。' };
  if (playing && !playingId.value) return { target: 'none', error: '播放器中没有可查询的声音，请先选择声音或写明曲名。' };
  if (page && !pageKind.value) return { target: 'none', error: '当前页面没有可查询的作品，请打开详情页或写明作品名。' };
  return { target: playing ? 'playing' : page ? 'page' : subject.value };
}

const inputSubject = computed(() => resolveSubject(input.value));
const subjectHint = computed(() => {
  const { target, error } = inputSubject.value;
  if (error) return error;
  if (target === subject.value) return '';
  const label = target === 'playing' ? player.chapter?.title : pageLabel.value;
  return contentToolsOpen.value && analysisTrack.value
    ? '提问对象与字幕范围不一致，请切换对象或收起内容助手。'
    : '根据问题，本次将查询「' + label + '」。';
});

function contextRequest(question: string, target: typeof subject.value): AiChatRequest {
  const request: AiChatRequest = { sessionId: sessionId.value, question };
  if (target === 'playing' && playingId.value) request.trackId = playingId.value;
  if (target !== 'page') return request;
  if (pageKind.value === 'creator') request.creatorId = Number(route.params.id);
  if (pageKind.value === 'track') request.trackId = Number(route.params.id);
  if (pageKind.value === 'album') request.albumId = Number(route.params.id);
  if (pageKind.value === 'ranking') {
    const category = Number(route.query.category || content.categoryOptions[0]?.id);
    if (Number.isSafeInteger(category) && category > 0) request.rankingCategoryId = category;
    request.rankingDimension = dimensions.includes(String(route.query.dimension)) ? String(route.query.dimension) : 'playStatNum';
  }
  return request;
}

async function submitContent(mode: 'overview' | 'highlights' | 'question') {
  if (sending.value || !analysisTrack.value) return;
  if (mode !== 'overview' && inputSubject.value.target !== subject.value) return;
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
  if (!question || sending.value || historyLoading.value || scope.value === 'restoring') return;
  if (isDemoMode) {
    const turn = ++sequence;
    messages.value.push({ key: turn, role: 'user', content: question }, { key: ++sequence, role: 'assistant', content: '当前为离线体验，公开资料助手尚未连接。', turnId: turn });
    rememberCurrent();
    return;
  }
  const saved = previous?.request || explicitRequest;
  const resolved = resolveSubject(question);
  if (!saved && resolved.error) return;
  const request = { ...(saved || contextRequest(question, resolved.target)), sessionId: sessionId.value };
  if (!previous?.request) {
    if (pageKind.value) {
      request.pagePath = route.path;
      request.pageTitle = pageLabel.value;
    }
    if (request.trackId && request.trackId === playingId.value && Number.isFinite(player.position) && player.position >= 0) {
      request.playbackPositionMs = Math.floor(player.position * 1000);
    }
  }
  const turn = ++sequence;
  messages.value.push({ key: turn, role: 'user', content: question }); input.value = '';
  const reply: Message = { key: ++sequence, role: 'assistant', content: '', request, turnId: turn };
  messages.value.push(reply);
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
  activeCredentials = requestSession(); activeTrace = ''; activeRequestSession.value = sessionId.value;
  const requestedSession = sessionId.value;
  rememberCurrent();
  followAnswers.value = true;
  sending.value = true;
  anchorTurn(turn);
  try {
    const response = await aiService.stream(request, {
      meta: (traceId) => { if (version === requestVersion) { activeTrace = traceId; target.traceId = traceId; } },
      cards: items => {
        if (version === requestVersion && !controller.signal.aborted && target.pending) target.pendingCards = items;
      },
      mediaPatch: patches => {
        if (version !== requestVersion || controller.signal.aborted || !target.pending) return;
        if (target.pendingCards) patchCards(target.pendingCards, patches);
        if (target.data?.mediaCards) patchCards(target.data.mediaCards, patches);
      },
      delta: text => { if (version === requestVersion && !controller.signal.aborted) { target.content += text; if (!outputFrame) outputFrame = requestAnimationFrame(() => { outputFrame = 0; if (sessionId.value === requestedSession) onScroll(); }); } },
      status: stage => { if (version === requestVersion) target.stage = stage; },
    }, { signal: controller.signal, session: activeCredentials });
    if (version !== requestVersion || controller.signal.aborted) return;
    target.data = response.data;
    target.data.mediaCards = readCards(response.data.mediaCards ?? target.pendingCards);
    target.content = response.data.answer;
  } catch (failure) {
    if (version !== requestVersion || controller.signal.aborted) return;
    if (failure instanceof AiStreamCancelled) target.cancelled = true;
    else { target.failed = true; target.notice = failure instanceof Error ? failure.message : '暂时无法取得回复，请稍后重试。'; }
  } finally {
    if (version === requestVersion) {
      target.pending = false;
      target.pendingCards = target.data ? undefined : readCards(target.pendingCards);
      requestController = undefined;
      sending.value = false;
      activeTrace = ''; activeCredentials = undefined;
      const draft = drafts.get(requestedSession); if (draft) draft.updatedAt = new Date().toISOString();
      persistGuest(); void loadSessions();
      if (!open.value || sessionId.value !== requestedSession) unread.value = true;
      if (sessionId.value === requestedSession) anchorTurn(turn);
      if (open.value && sessionId.value === requestedSession) void nextTick(() => { if (overlay.top.value && version === requestVersion) inputEl.value?.focus({ preventScroll: true }); });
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
    await aiService.feedback({ traceId: message.data.traceId, question: message.question || message.request?.question || '', answerDigest: message.content.slice(0, 200), helpful, reason }, { signal: controller.signal, session: requestSession() });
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
  <button ref="launchEl" class="ai-fab" :aria-expanded="open" aria-controls="ai-support-panel" :aria-label="open ? '关闭公开资料助手' : sending ? '助手正在生成，打开查看' : unread ? '助手有新回复，打开查看' : '打开公开资料助手'" @click="togglePanel(!open)"><AppIcon :name="open ? 'X' : 'MessageCircle'" :size="22" /><span v-if="!open && (sending || unread)" class="ai-activity-dot" :class="{ breathing: sending }" aria-hidden="true"></span></button>
  <Transition name="ai-drawer">
    <section v-show="open" id="ai-support-panel" ref="panelEl" class="ai-panel" :inert="!open" :class="{ 'is-resizing': panelSize.dragging.value, 'history-visible': historyOpen }" :style="{ ...overlay.style.value, ...panelSize.style.value }" role="dialog" :aria-modal="overlay.modal.value || undefined" aria-labelledby="ai-support-title">
      <header class="ai-header">
        <span class="ai-mark"><AppIcon name="MessageCircle" :size="20" /></span>
        <div class="ai-heading"><strong id="ai-support-title">{{ help ? '页面状态助手' : '公开资料助手' }}</strong><small>{{ help ? help.source : '排行榜 · 专辑资料 · 审核知识' }}</small></div>
        <div class="ai-size-presets" role="group" aria-label="助手窗口宽度"><span class="ai-size-pill" :style="{ transform: `translateX(${panelSize.width.value < 500 ? 0 : panelSize.width.value < 660 ? 100 : 200}%)` }" aria-hidden="true"></span><button v-for="preset in [{ label: '紧凑', value: 440 }, { label: '标准', value: 560 }, { label: '宽敞', value: 760 }]" :key="preset.value" type="button" :aria-pressed="preset.value === 440 ? panelSize.width.value < 500 : preset.value === 560 ? panelSize.width.value >= 500 && panelSize.width.value < 660 : panelSize.width.value >= 660" @click="panelSize.preset(preset.value)">{{ preset.label }}</button></div>
        <button v-if="!help" class="icon-button" :aria-expanded="historyOpen" aria-controls="ai-session-history" aria-label="显示或收起历史会话" @click="historyOpen = !historyOpen"><AppIcon name="History" :size="18" /></button>
        <button v-if="!help" class="icon-button" aria-label="新对话" title="新对话" :disabled="!messages.length" @click="reset"><AppIcon name="Plus" :size="18" /></button>
        <button class="icon-button" aria-label="关闭助手" @click="togglePanel(false)"><AppIcon name="X" :size="18" /></button>
      </header>
      <output v-if="panelSize.dragging.value" class="ai-size-hud" aria-live="off">{{ Math.round(panelSize.width.value) }} × {{ Math.round(panelSize.height.value) }}</output>
      <section v-if="help" class="ai-page-help"><h2>{{ help.title }}</h2><p role="status">{{ help.answer }}</p><nav aria-label="后续操作"><RouterLink v-for="action in help.actions" :key="action.to" class="text-link" :to="action.to" @click="togglePanel(false)">{{ action.label }}</RouterLink><button v-if="pageHelp?.inspect.value" class="text-link" @click="pageHelp.inspect.value(); togglePanel(false)">核对本人保存记录</button></nav><button ref="helpBack" class="secondary-button" @click="togglePanel(false)">返回当前页面</button></section>
      <div v-else class="ai-workspace">
      <aside v-if="historyOpen" id="ai-session-history" class="ai-session-history" aria-label="历史会话" @keydown.esc.stop="historyOpen = false"><header><strong>你的会话</strong><button class="icon-button" aria-label="收起会话列表" @click="historyOpen = false"><AppIcon name="PanelLeftClose" :size="16" /></button></header><p>{{ auth.isAuthenticated && !isDemoMode ? '当前账号 · 服务端保留30天' : '游客 · 仅此浏览器保留最近20段' }}</p><p v-if="historyError" role="status">{{ historyError }} <button @click="loadSessions">重新读取</button></p><div class="ai-session-list"><article v-for="item in sessionItems" :key="item.sessionId" :class="{ selected: sessionId === item.sessionId }"><button class="ai-session-select" :aria-current="sessionId === item.sessionId ? 'true' : undefined" @click="selectSession(item.sessionId)"><strong>{{ item.title }}</strong><small>{{ item.messageCount }} 条消息<template v-if="sending && activeRequestSession === item.sessionId"> · 生成中</template></small></button><button class="icon-button" :aria-label="`删除会话：${item.title}`" @click="deleting = deleting === item.sessionId ? '' : item.sessionId"><AppIcon name="X" :size="14" /></button><div v-if="deleting === item.sessionId" class="ai-delete-confirm"><p>删除此会话？不能撤销。</p><button @click="deleting = ''">取消</button><button @click="removeSession(item.sessionId)">确认删除</button></div></article><p v-if="!sessionItems.length">还没有已保存的会话。</p></div><button class="secondary-button" @click="reset(); historyOpen = false"><AppIcon name="Plus" :size="14" />新对话</button></aside>
      <div class="ai-conversation">
      <div ref="listEl" class="ai-messages" role="log" aria-label="对话记录" aria-live="polite" :aria-busy="sending" @scroll="onScroll">
        <ContentSkeleton v-if="historyLoading" variant="message" label="正在读取历史会话" />
        <div v-else-if="!messages.length" class="ai-welcome">
          <span class="eyebrow">从一个问题开始</span><h2>下一段好声音，<br />一起找找看。</h2><p>榜单会先查询实时接口；内容回答参考公开资料与已审核的知识。</p>
          <div class="ai-prompts"><button v-for="prompt in prompts" :key="prompt" :disabled="sending" @click="submit(prompt)">{{ prompt }}<AppIcon name="ArrowUpRight" :size="14" /></button></div>
        </div>
        <article v-for="message in messages" :key="message.key" class="ai-message" :class="message.role" :data-turn-id="message.role === 'user' ? message.key : undefined" :data-reply-to="message.turnId">
          <span class="ai-role">{{ message.role === 'user' ? '你' : '公开资料助手' }}</span>
          <AiAnswerText v-if="message.content" :content="message.content" :format-steps="message.role === 'assistant'" />
          <span v-if="message.pending && message.content" class="ai-breathing-caret" aria-label="正在生成"></span>
          <ContentSkeleton v-else-if="message.pending" variant="message" :label="message.stage === 'answering' ? '正在依据来源生成回答' : '正在查询公开资料'" />
          <span v-if="message.data?.queryStatus" class="ai-status" :class="message.data.queryStatus">{{ statusLabel[message.data.queryStatus] }}</span>
          <AiRankingCard v-if="message.data?.ranking" :ranking="message.data.ranking" :media-cards="message.data.mediaCards" />
          <AiEvidenceCards v-if="message.data?.businessEvidence?.length || message.data?.mediaCards?.length || message.pendingCards?.length"
            :evidence="message.data?.ranking ? [] : message.data?.businessEvidence || []"
            :ranked-paths="message.data?.ranking?.entries.map(entry => entry.path)"
            :media-cards="message.data ? message.data.mediaCards : message.pendingCards"
            :clarification="message.data?.queryStatus === 'clarification'" />
          <AiCitationList v-if="message.data?.citations?.length" :citations="message.data.citations" />
          <AiQueryDetails v-if="message.data" :response="message.data" />
          <AiAnswerActions v-if="message.role === 'assistant' && message.content && !message.cancelled && !message.pending" :trace-id="message.data?.traceId" :feedback="message.feedback" :pending="message.feedbackPending" :retryable="Boolean(message.request) && (message.failed || message.data?.queryStatus === 'unavailable' || message.data?.queryStatus === 'generation_failed')" :busy="sending" @copy="copyAnswer(message)" @feedback="(helpful, reason) => rate(message, helpful, reason)" @retry="submit(message.request?.question, message)" />
          <div v-if="message.cancelled" class="ai-stopped"><span>已停止生成</span><button v-if="message.content" @click="copyAnswer(message)">复制片段</button><button v-if="message.request" :disabled="sending" @click="submit(message.request.question, message)">重新生成</button></div>
          <p v-if="message.notice" class="ai-notice" role="status">{{ message.notice }}</p>
        </article>
      </div>
      <button v-if="currentSending && !followAnswers" type="button" class="ai-latest" @click="scrollToBottom">正在生成 · 查看最新<AppIcon name="ArrowRight" :size="14" /></button>
      <form class="ai-composer" @submit.prevent="sendInput()">
        <label class="ai-subject">本次提问对象<select v-model="subject" @change="subjectTouched = true"><option v-if="pageKind" value="page">当前页面 · {{ pageLabel }}</option><option v-if="playingId" value="playing">播放器 · {{ player.chapter?.title }}</option><option value="none">通用问题</option></select></label>
        <details v-if="analysisTrack" :open="contentToolsOpen" class="ai-content-tools" @toggle="contentToolsOpen = ($event.target as HTMLDetailsElement).open"><summary>当前声音内容助手</summary><p>仅使用公开免费、已审核且音频版本匹配的字幕。语义摘要与亮点依据实际原文生成并附时间引用；模型不可用时明确降级，不伪造分析。展开时发送也使用下方范围，收起后恢复普通问答。</p><label>字幕范围<select v-model="contentRange" :disabled="sending"><option value="heard">限定结束时间，避免后续正文</option><option value="all">允许使用全部有效字幕</option></select></label><label v-if="contentRange === 'heard'">结束时间上限（秒）<input v-model="manualBoundary" :disabled="sending" type="text" inputmode="decimal" :placeholder="analysisPosition === null ? '请手动填写；不会自动扩大范围' : `留空使用当前进度 ${analysisPosition} 秒`" /></label><small v-if="contentRange === 'heard'">只使用在上限前完整结束的句子，跨越边界的句子会排除。手填时间是本次范围，不代表已验证收听进度。概览和亮点会按需调用模型，缓存与预算由后端控制。</small><div><button type="button" :disabled="sending" @click="submitContent('overview')">章节摘要</button><button type="button" :disabled="sending" @click="submitContent('highlights')">主题亮点</button><button type="button" :disabled="sending || !input.trim()" @click="submitContent('question')">问当前声音</button></div><p v-if="analysisNotice" role="status">{{ analysisNotice }}</p></details>
        <p v-if="subjectHint" class="ai-context" role="status">{{ subjectHint }}</p>
        <p v-if="sending && !currentSending" class="ai-context">另一个会话正在生成，你可以继续查看历史。</p>
        <div class="ai-input"><textarea ref="inputEl" v-model="input" rows="2" maxlength="500" placeholder="问问榜首是谁，或了解一张专辑…" aria-label="输入客服问题" :disabled="sending || scope === 'restoring'" @keydown="onKeydown" /><button v-if="sending" class="ai-stop" type="button" aria-label="停止生成" title="停止生成，保留已输出内容" @click="cancelPending"><span aria-hidden="true"></span></button><button v-else class="ai-send" type="submit" :disabled="!input.trim() || historyLoading || scope === 'restoring'" aria-label="发送问题"><AppIcon name="ArrowUpRight" :size="18" /></button></div>
        <div class="ai-input-meta"><span>Enter 发送 · Shift + Enter 换行</span><span>{{ input.length }}/500</span></div>
      </form>
      </div></div>
      <template v-if="panelSize.desktop.value"><div v-for="direction in ['left', 'top', 'corner'] as const" :key="direction" class="ai-resize-handle" :class="direction" role="separator" tabindex="0" :aria-label="direction === 'left' ? '调整助手宽度，左右键调整' : direction === 'top' ? '调整助手高度，上下键调整' : '调整助手窗口大小，方向键调整'" :aria-orientation="direction === 'left' ? 'vertical' : 'horizontal'" @pointerdown="panelSize.resize($event, direction)" @keydown="panelSize.keyboard($event, direction)" @dblclick="panelSize.preset(560)"></div></template>
    </section>
  </Transition>
</template>

<style scoped>
.ai-page-help{padding:20px;display:grid;align-content:start;gap:16px;overflow:auto;overflow-wrap:anywhere}.ai-page-help p{line-height:var(--body-leading,1.6)}.ai-page-help nav{display:flex;flex-wrap:wrap;gap:12px}.ai-page-help button{justify-self:start}.ai-subject{display:flex;gap:8px;align-items:center;font-size:12px;color:var(--muted)}.ai-subject select{min-width:0;max-width:70%;background:var(--surface-elevated);color:var(--text);border-radius:6px;padding:4px 8px}
.ai-fab{position:fixed;right:26px;bottom:calc(var(--player) + 26px);width:52px;height:52px;border-radius:50%;background:var(--surface-elevated);color:var(--text);display:grid;place-items:center;border:1px solid var(--line);box-shadow:var(--shadow-card);z-index:130;transition:transform var(--dur-fast) var(--ease-spotify),background-color var(--dur-fast) var(--ease-spotify)}
.ai-fab:hover{transform:scale(1.04);background:var(--surface-hover)}
.ai-panel{position:fixed;right:26px;bottom:calc(var(--player) + 90px);width:440px;height:min(690px,calc(100dvh - var(--player) - 112px));display:flex;flex-direction:column;background:var(--surface-overlay);border:1px solid var(--line);border-radius:var(--radius-panel);box-shadow:var(--shadow-overlay);z-index:131;overflow:hidden;color:var(--text)}
.ai-header{display:flex;align-items:center;gap:10px;padding:17px 16px;border-bottom:1px solid var(--line);flex-shrink:0}
.ai-mark{display:grid;place-items:center;width:38px;height:38px;background:var(--accent-soft);color:var(--primary);border:1px solid var(--accent-line);border-radius:12px}
.ai-heading{flex:1;min-width:0}.ai-heading strong{display:block;font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.ai-heading small{display:block;margin-top:5px;font-size:12px;color:var(--muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.ai-header>.icon-button,.ai-mark{flex-shrink:0}
.ai-messages{flex:1;min-height:0;overflow-y:auto;overscroll-behavior:contain;padding:20px 17px 36px;display:flex;flex-direction:column;gap:20px}
.ai-welcome{padding:10px 4px}.ai-welcome .eyebrow{font-size:10px;color:var(--primary)}.ai-welcome h2{font-size:25px;line-height:1.5;font-weight:600;margin:12px 0}.ai-welcome>p{font-size:12px;line-height:1.9;color:var(--muted);max-width:320px}
.ai-prompts{display:grid;gap:8px;margin-top:22px}.ai-prompts button{display:flex;justify-content:space-between;align-items:center;text-align:left;gap:10px;border:1px solid var(--line);border-radius:10px;padding:12px;background:var(--raised);color:var(--text);font-size:12px}.ai-prompts button:hover{border-color:var(--primary)}
.ai-message{min-width:0;max-width:100%;flex-shrink:0}.ai-role{display:block;font-size:10px;color:var(--muted);margin-bottom:7px}.ai-message.user{align-self:flex-end;max-width:90%;border:1px solid var(--accent-line);background:var(--accent-soft);border-radius:14px 14px 3px 14px;padding:11px 14px}.ai-message.user .ai-role{color:var(--primary)}
.ai-status{display:inline-block;margin-top:10px;font-size:12px;background:var(--accent-soft);color:var(--primary);padding:3px 9px;border-radius:999px}.ai-status.unavailable,.ai-status.refused,.ai-status.generation_failed{color:var(--warning);background:var(--surface-elevated)}
.ai-cancel{font-size:11px;color:var(--primary);margin-bottom:9px;padding:5px 0}.ai-notice{color:var(--muted);font-size:10px;margin-top:8px;line-height:1.8}
.ai-content-tools{font-size:11px;color:var(--muted);margin:0 0 12px;max-height:210px;overflow:auto}.ai-content-tools summary{cursor:pointer;color:var(--text)}.ai-content-tools p,.ai-content-tools small{font-size:10px;line-height:1.8;display:block;margin-top:8px}.ai-content-tools label{display:block;font-size:10px;margin-top:9px}.ai-content-tools select,.ai-content-tools input{display:block;width:100%;margin-top:5px;padding:7px;border:1px solid var(--line);border-radius:7px;background:var(--input-bg);color:var(--text);font:inherit;font-size:11px;box-sizing:border-box}.ai-content-tools>div{display:flex;gap:8px;flex-wrap:wrap;margin-top:9px}.ai-content-tools button{font-size:10px;padding:5px 7px;border:1px solid var(--line);border-radius:7px;color:var(--primary)}.ai-content-tools button:disabled{opacity:.5}.ai-content-tools :is(input,select,summary):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.ai-composer{padding:12px 16px;border-top:1px solid var(--line);flex-shrink:0}.ai-context{display:block;color:var(--muted);font-size:10px;margin-bottom:9px}.ai-input{display:flex;align-items:flex-end;gap:8px;border:1px solid var(--line);border-radius:12px;background:var(--input-bg);padding:10px}.ai-input:focus-within{border-color:var(--focus-ring);outline:2px solid var(--focus-ring);outline-offset:3px}.ai-input textarea{resize:none;flex:1;min-width:0;max-height:100px;background:transparent;border:0;outline:none;color:var(--text);font:inherit;font-size:12px;line-height:1.8}.ai-send{display:grid;place-items:center;width:32px;height:32px;border-radius:9px;background:var(--primary);color:var(--on-primary);flex-shrink:0}.ai-send:disabled{opacity:.45;cursor:default}.ai-input-meta{display:flex;justify-content:space-between;font-size:9px;color:var(--muted);margin-top:8px}.ai-panel button:focus-visible,.ai-panel a:focus-visible,.ai-fab:focus-visible,.ai-details summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.ai-drawer-enter-active,.ai-drawer-leave-active{transition:opacity var(--motion-panel) var(--ease-out-expo),transform var(--motion-panel) var(--ease-out-expo);will-change:transform,opacity}.ai-drawer-enter-from,.ai-drawer-leave-to{opacity:0;transform:translate3d(16px,0,0)}.ai-drawer-leave-active{pointer-events:none}
@media(max-width:720px){.ai-panel{left:10px;right:10px;width:auto;bottom:calc(var(--player) + 66px);height:min(650px,calc(100dvh - var(--player) - 86px))}.ai-fab{right:14px;bottom:calc(var(--player) + 12px);width:44px;height:44px}.ai-messages{padding:16px 14px}.ai-heading small{font-size:10px}.ai-input-meta{font-size:8px}}
@media(prefers-reduced-motion:reduce){.ai-drawer-enter-active,.ai-drawer-leave-active,.ai-fab{transition:none}.spin{animation:none}}
.ai-panel{container-type:inline-size;container-name:ai-panel;overflow:visible;background:#181818;right:calc(22px + var(--right-offset,0px));transition:right var(--motion-panel) var(--ease-spotify)}
.ai-fab{right:calc(22px + var(--right-offset,0px));transition:right var(--motion-panel) var(--ease-spotify),transform var(--motion-fast),background-color var(--motion-fast)}
.ai-header{border-radius:8px 8px 0 0;flex-shrink:0}.ai-workspace{position:relative;display:flex;flex:1;min-height:0;overflow:hidden;border-radius:0 0 8px 8px}.ai-conversation{display:flex;flex-direction:column;flex:1;min-width:0;min-height:0}.ai-messages{mask-image:linear-gradient(transparent,#000 12px,#000 calc(100% - 12px),transparent);overflow-anchor:none}.ai-message{flex-shrink:0;overflow-wrap:anywhere}.ai-composer{max-height:55%;overflow:auto}.ai-prompts{display:grid;grid-template-columns:minmax(0,1fr)}
.ai-session-history{position:absolute;z-index:4;inset:0 auto 0 0;width:min(260px,90%);padding:16px;background:var(--surface-base);border-right:1px solid var(--line);display:flex;flex-direction:column;gap:12px;overflow:hidden}.ai-session-history>header{display:flex;align-items:center;justify-content:space-between;font-size:14px}.ai-session-history p{font-size:12px;color:var(--muted);line-height:1.6}.ai-session-list{flex:1;overflow:auto;min-height:0;display:flex;flex-direction:column;gap:6px}.ai-session-list article{display:flex;flex-wrap:wrap;align-items:center;gap:4px;padding:6px;border-radius:6px;border:1px solid transparent}.ai-session-list article.selected{background:var(--surface-hover)}.ai-session-select{flex:1;min-width:0;text-align:left;padding:4px}.ai-session-select strong{display:block;font-size:13px;font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.ai-session-select small{display:block;color:var(--muted);font-size:12px;margin-top:5px}.ai-delete-confirm{width:100%;padding:8px;background:var(--surface-elevated);border-radius:6px}.ai-delete-confirm button{font-size:12px;text-decoration:underline;margin:6px 12px 0 0}
.ai-size-presets{position:relative;display:flex;align-self:center;margin:0;background:var(--surface-base);border-radius:999px;width:168px;flex-shrink:0;isolation:isolate}.ai-size-presets button{flex:1;padding:7px 0;font-size:12px;color:var(--muted);z-index:1}.ai-size-presets button[aria-pressed=true]{color:var(--text)}.ai-size-pill{position:absolute;inset:2px auto 2px 2px;width:calc((100% - 4px)/3);border-radius:999px;background:var(--surface-hover);transition:transform var(--motion-base,var(--dur-base)) var(--ease-spotify)}.ai-size-hud{position:absolute;top:12px;left:50%;transform:translateX(-50%);z-index:8;padding:6px 12px;border-radius:999px;background:var(--selected-bg);color:var(--selected-text);font-size:12px;font-variant-numeric:tabular-nums;pointer-events:none}
@container ai-panel (max-width:620px){.ai-size-presets{display:none}}
@media(max-width:720px){.ai-messages{padding-bottom:36px}.ai-heading small{font-size:12px}}
.ai-resize-handle{position:absolute;z-index:6;touch-action:none}.ai-resize-handle.left{left:-4px;top:12px;bottom:12px;width:8px;cursor:ew-resize}.ai-resize-handle.top{top:-4px;left:12px;right:12px;height:8px;cursor:ns-resize}.ai-resize-handle.corner{top:-5px;left:-5px;width:16px;height:16px;cursor:nwse-resize}.ai-resize-handle:focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}.ai-resize-handle:hover{background:#ffffff18;border-radius:4px}.ai-panel.is-resizing{transition:none;user-select:none}
.ai-stop{display:grid;place-items:center;width:34px;height:34px;flex-shrink:0;background:var(--selected-bg);border-radius:50%;color:var(--selected-text)}.ai-stop>span{width:12px;height:12px;border-radius:2px;background:currentColor}.ai-stopped{display:flex;flex-wrap:wrap;align-items:center;gap:12px;margin-top:12px;font-size:12px;color:var(--muted)}.ai-stopped>span{padding:4px 8px;border-radius:999px;background:var(--surface-hover)}.ai-stopped button{color:var(--text);text-decoration:underline}.ai-latest{display:flex;align-items:center;gap:8px;align-self:center;flex-shrink:0;background:var(--surface-hover);border:1px solid var(--line);font-size:12px;border-radius:999px;padding:8px 14px;margin:0 12px 8px}.ai-latest svg{transform:rotate(90deg)}.ai-breathing-caret{display:inline-block;width:5px;height:15px;vertical-align:middle;border-radius:2px;background:var(--text);animation:ai-breathe 1.4s ease-in-out infinite}.ai-activity-dot{position:absolute;right:0;top:0;width:10px;height:10px;background:var(--text);border:2px solid var(--surface-base);border-radius:50%}.ai-activity-dot.breathing{animation:ai-breathe 1.4s ease-in-out infinite}@keyframes ai-breathe{50%{opacity:.35}}
@container ai-panel (min-width:520px){.ai-prompts{grid-template-columns:repeat(2,minmax(0,1fr))}}
@container ai-panel (min-width:660px){.ai-session-history{position:relative;inset:auto;width:210px;flex:0 0 210px}.ai-workspace{align-items:stretch}}
@media(max-width:720px){.ai-size-presets,.ai-resize-handle{display:none}.ai-panel{right:10px;overflow:hidden}.ai-fab{right:14px}.ai-composer{max-height:50%}.ai-session-history{width:min(280px,90%)}}
@media(prefers-reduced-motion:reduce){.ai-breathing-caret,.ai-activity-dot.breathing{animation:none}.ai-size-pill,.ai-fab,.ai-panel{transition:none}}
</style>
