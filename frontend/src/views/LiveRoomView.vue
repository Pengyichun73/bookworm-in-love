<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { liveService } from '../api';
import type { LiveInterfaceRes, LiveMicRequestInterface } from '../api/live/interfaces';
import { WebSocket_BASE_URL } from '../config/confjg';
import { isDemoMode } from '../config';
import AppIcon from '../components/AppIcon.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';

interface ChatItem {
  key: string;
  type: 'chat' | 'notice';
  name: string;
  content: string;
  time: string;
  isMe: boolean;
}

const route = useRoute();
const room = ref<LiveInterfaceRes | null>(null);
const loading = ref(false);
const error = ref('');
const chatItems = ref<ChatItem[]>([]);
const onlineCount = ref(0);
const draft = ref('');
const connected = ref(false);
const chatList = ref<HTMLElement>();
const playerHost = ref<HTMLElement>();
const myUserId = ref<number | null>(null);
const following = ref(false);
const followLoading = ref(false);
const micRequest = ref<LiveMicRequestInterface | null>(null);
const micLoading = ref(false);
const pendingMic = ref<LiveMicRequestInterface[]>([]);
const isOwner = computed(() => Boolean(room.value?.owner)
  || (myUserId.value !== null && room.value !== null && myUserId.value === room.value.userId));

let socket: WebSocket | null = null;
let heartbeatTimer: number | null = null;
let reconnectTimer: number | null = null;
let player: { dispose?: () => void } | null = null;
let manuallyClosed = false;

const roomId = computed(() => Number(route.params.id));
const playable = computed(() => Boolean(room.value?.playable && room.value?.playUrl));
const ownerName = computed(() => room.value?.hostNickname || '主播');
const micStatusText = computed(() => {
  if (!micRequest.value) return '';
  if (micRequest.value.status === 'pending') return '连麦申请待主播处理';
  if (micRequest.value.status === 'approved') return '连麦申请已通过，媒体通道待接入';
  return '连麦申请未通过';
});

async function loadRoom() {
  if (isDemoMode) { error.value = '当前为离线体验，直播服务尚未连接。'; return; }
  loading.value = true;
  error.value = '';
  try {
    const response = await liveService.getLiveInfo(roomId.value);
    room.value = response.data;
    void loadCurrentUser();
    void loadFollowStatus();
    void loadMicState();
    if (room.value?.playable && room.value.playUrl) {
      await nextTick();
      await mountPlayer(room.value.playUrl);
    }
    connectChat();
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '直播间暂时无法加载';
  } finally {
    loading.value = false;
  }
}

async function loadCurrentUser() {
  if (!localStorage.getItem('token')) return;
  try {
    const response = await liveService.getCurrentUserId();
    const userId = Number(response.data);
    if (userId > 0) {
      myUserId.value = userId;
      void loadMicState();
    }
  } catch {
    myUserId.value = null;
  }
}

async function loadFollowStatus() {
  if (!room.value?.userId || !localStorage.getItem('token')) return;
  try {
    const response = await liveService.getFollowStatus(room.value.userId);
    following.value = Boolean(response.data);
  } catch {
    following.value = false;
  }
}

async function toggleFollow() {
  if (!room.value?.userId) return;
  if (!localStorage.getItem('token')) {
    addNotice('登录后可以关注主播。');
    return;
  }
  if (room.value.userId === myUserId.value) return;
  followLoading.value = true;
  try {
    if (following.value) {
      await liveService.unfollowHost(room.value.userId);
      following.value = false;
      addNotice('已取消关注');
    } else {
      await liveService.followHost(room.value.userId);
      following.value = true;
      addNotice('已关注主播');
    }
  } catch (failure) {
    addNotice(failure instanceof Error ? failure.message : '关注操作失败');
  } finally {
    followLoading.value = false;
  }
}

async function loadMicState() {
  if (!room.value || !localStorage.getItem('token')) return;
  try {
    if (room.value.owner || room.value.userId === myUserId.value) {
      const response = await liveService.getPendingMic(room.value.id);
      pendingMic.value = Array.isArray(response.data) ? response.data : [];
      return;
    }
    const response = await liveService.getCurrentMic(room.value.id);
    micRequest.value = response.data || null;
  } catch {
    micRequest.value = null;
    pendingMic.value = [];
  }
}

async function applyMic() {
  if (!room.value || micLoading.value) return;
  if (!localStorage.getItem('token')) {
    addNotice('登录后可以申请连麦。');
    return;
  }
  micLoading.value = true;
  try {
    const response = await liveService.applyMic(room.value.id);
    micRequest.value = response.data;
    addNotice('连麦申请已发送，等待主播处理。');
  } catch (failure) {
    addNotice(failure instanceof Error ? failure.message : '连麦申请失败');
  } finally {
    micLoading.value = false;
  }
}

async function handleMic(request: LiveMicRequestInterface, approve: boolean) {
  try {
    await liveService.handleMic(request.id, approve);
    pendingMic.value = pendingMic.value.filter(item => item.id !== request.id);
    addNotice(approve ? '已通过连麦申请，媒体通道待接入。' : '已拒绝连麦申请。');
  } catch (failure) {
    addNotice(failure instanceof Error ? failure.message : '处理连麦申请失败');
  }
}

async function mountPlayer(playUrl: string) {
  await loadTcPlayer();
  const container = playerHost.value;
  if (!container || !window.TCPlayer) return;
  container.innerHTML = '';
  const video = document.createElement('video');
  video.id = 'live-player';
  video.setAttribute('playsinline', 'true');
  container.appendChild(video);
  player = window.TCPlayer('live-player', { autoplay: true, playsinline: true, width: '100%', height: '100%' }) as { dispose?: () => void };
  (player as unknown as { src: (url: string) => void }).src(playUrl);
}

function loadTcPlayer(): Promise<void> {
  if (window.TCPlayer) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const css = document.createElement('link');
    css.rel = 'stylesheet';
    css.href = 'https://web.sdk.qcloud.com/player/tcplayer/release/v4.8.0/tcplayer.min.css';
    document.head.appendChild(css);
    const script = document.createElement('script');
    script.src = 'https://web.sdk.qcloud.com/player/tcplayer/release/v4.8.0/tcplayer.v4.8.0.min.js';
    script.onload = () => resolve();
    script.onerror = () => reject(new Error('播放器资源加载失败'));
    document.body.appendChild(script);
  });
}

function connectChat() {
  if (isDemoMode) return;
  const token = localStorage.getItem('token');
  if (!token) {
    addNotice('登录后可以参与聊天。');
    return;
  }
  manuallyClosed = false;
  const base = WebSocket_BASE_URL.replace(/\/$/, '');
  const endpoint = base.endsWith('/api/websocket') ? `${base}/${roomId.value}` : `${base}/api/websocket/${roomId.value}`;
  const url = endpoint.startsWith('ws://') || endpoint.startsWith('wss://')
    ? endpoint
    : `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}${endpoint.startsWith('/') ? '' : '/'}${endpoint}`;
  socket = new WebSocket(url);

  socket.onopen = () => {
    connected.value = true;
    socket?.send(JSON.stringify({ msgType: '2', msgContent: token }));
    startHeartbeat();
  };
  socket.onmessage = event => {
    try {
      handleMessage(JSON.parse(event.data));
    } catch {
      // 忽略非 JSON 消息
    }
  };
  socket.onclose = event => {
    connected.value = false;
    stopHeartbeat();
    if (event.code === 4001 || event.code === 1008) {
      addNotice('登录状态已失效，请重新登录后再进入直播间。');
      return;
    }
    if (!manuallyClosed) {
      reconnectTimer = window.setTimeout(connectChat, 2000);
    }
  };
  socket.onerror = () => { connected.value = false; };
}

function startHeartbeat() {
  stopHeartbeat();
  heartbeatTimer = window.setInterval(() => {
    if (socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ msgType: '0' }));
  }, 30000);
}

function stopHeartbeat() {
  if (heartbeatTimer) { window.clearInterval(heartbeatTimer); heartbeatTimer = null; }
}

function handleMessage(message: { msgType?: string; msgContent?: unknown; fromUser?: { userId?: number; nickname?: string }; time?: string }) {
  if (message.msgType === '2') {
    myUserId.value = Number(message.msgContent) || null;
    void loadMicState();
    return;
  }
  if (message.msgType === '4') {
    onlineCount.value = Number(message.msgContent || 0);
    return;
  }
  if (message.msgType === '5') {
    addNotice(String(message.msgContent || ''));
    return;
  }
  if (message.msgType === '6') {
    if (isOwner.value) {
      addNotice(`收到新的连麦申请（用户 ${message.msgContent ?? ''}）。`);
      void loadMicState();
    }
    return;
  }
  if (message.msgType === '7') {
    const content = message.msgContent as { userId?: number; approved?: boolean } | undefined;
    if (content && Number(content.userId) === myUserId.value) {
      micRequest.value = {
        id: micRequest.value?.id || 0,
        roomId: roomId.value,
        userId: myUserId.value || 0,
        status: content.approved ? 'approved' : 'rejected',
        createTime: micRequest.value?.createTime || '',
        updateTime: new Date().toISOString(),
      };
      addNotice(content.approved ? '主播已通过你的连麦申请，媒体通道待接入。' : '主播暂未通过你的连麦申请。');
    }
    return;
  }
  if (message.msgType === '-1') {
    addNotice('登录状态已失效，请重新登录。');
    return;
  }
  if (message.msgType === '1') {
    chatItems.value.push({
      key: `${Date.now()}-${Math.random()}`,
      type: 'chat',
      name: message.fromUser?.nickname || `听书人${message.fromUser?.userId ?? ''}`,
      content: String(message.msgContent ?? ''),
      time: message.time || '',
      isMe: myUserId.value !== null && Number(message.fromUser?.userId) === myUserId.value,
    });
    trimChat();
    scrollChatToBottom();
  }
}

function addNotice(content: string) {
  if (!content) return;
  chatItems.value.push({ key: `${Date.now()}-${Math.random()}`, type: 'notice', name: '系统', content, time: '', isMe: false });
  trimChat();
  scrollChatToBottom();
}

function trimChat() {
  if (chatItems.value.length > 200) chatItems.value = chatItems.value.slice(-200);
}

function scrollChatToBottom() {
  void nextTick(() => {
    if (chatList.value) chatList.value.scrollTop = chatList.value.scrollHeight;
  });
}

function sendMessage() {
  const content = draft.value.trim();
  if (!content || socket?.readyState !== WebSocket.OPEN) return;
  socket.send(JSON.stringify({ msgType: '1', msgContent: content }));
  draft.value = '';
}

onMounted(loadRoom);
onBeforeUnmount(() => {
  manuallyClosed = true;
  if (reconnectTimer) window.clearTimeout(reconnectTimer);
  stopHeartbeat();
  if (socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ msgType: '3' }));
  socket?.close();
  player?.dispose?.();
});
</script>

<template>
  <ContentSkeleton v-if="loading" variant="track" label="正在读取直播间" />

  <section v-else-if="error" class="empty-state">
    <AppIcon name="Radio" :size="40" />
    <h2>这场直播暂时无法抵达</h2>
    <p>{{ error }}</p>
    <RouterLink class="secondary-button" to="/live">返回直播列表<AppIcon name="ArrowRight" :size="16" /></RouterLink>
  </section>

  <template v-else-if="room">
    <nav class="breadcrumbs" aria-label="面包屑"><RouterLink to="/live">直播电台</RouterLink><AppIcon name="ChevronRight" :size="13" /><span>{{ room.liveTitle }}</span></nav>
    <section class="live-layout">
      <div class="live-stage">
        <div v-if="playable" ref="playerHost" class="live-player"><span class="live-flag"><i></i>LIVE</span></div>
        <div v-else class="live-player placeholder">
          <span class="live-flag off">{{ room.cssConfigured ? room.status === '2' ? '已结束' : '暂不可播' : '未配置' }}</span>
          <span class="placeholder-icon"><AppIcon name="Radio" :size="34" /></span>
          <strong>{{ room.cssConfigured ? room.status === '2' ? '本场直播已结束' : '本场暂不可播放' : '推拉流未配置' }}</strong>
          <p>{{ room.cssConfigured ? '暂时无法提供可播放的直播画面。' : '配置腾讯云直播环境变量后，这里会显示实时画面。' }}</p>
        </div>
        <header class="live-header">
          <div>
            <span class="eyebrow">{{ playable ? 'NOW LIVE' : '直播间信息' }}</span>
            <h1>{{ room.liveTitle }}</h1>
            <p class="live-meta"><span class="host-avatar"><AppIcon name="User" :size="11" /></span>{{ ownerName }}<span class="dot">·</span>{{ room.location || '线上直播间' }}<span class="dot">·</span>{{ room.viewCount }} 人次</p>
          </div>
          <div class="live-actions">
            <button v-if="!isOwner" class="secondary-button compact" :disabled="followLoading" @click="toggleFollow">
              <AppIcon :name="following ? 'Check' : 'Plus'" :size="14" />{{ following ? '已关注' : '关注主播' }}
            </button>
            <button v-if="!isOwner && room.playable" class="secondary-button compact" :disabled="micLoading || micRequest?.status === 'pending' || micRequest?.status === 'approved'" @click="applyMic">
              <AppIcon name="Mic" :size="14" />{{ micRequest?.status === 'pending' ? '申请中' : micRequest?.status === 'approved' ? '已通过' : '申请连麦' }}
            </button>
            <span class="quiet-tag">{{ connected ? `在线 ${onlineCount}` : '聊天未连接' }}</span>
          </div>
        </header>
        <p v-if="!isOwner && micStatusText" class="mic-note">{{ micStatusText }}。连麦为申请制，当前不建立音视频媒体通道。</p>
      </div>

      <aside class="live-chat">
        <header><strong>聊天室</strong><span>{{ connected ? `${onlineCount} 人在线` : '未连接' }}</span></header>
        <div ref="chatList" class="chat-list">
          <p v-if="!chatItems.length" class="chat-empty">还没有消息，说点什么吧。</p>
          <p v-for="item in chatItems" :key="item.key" class="chat-item" :class="{ notice: item.type === 'notice', mine: item.isMe }">
            <span v-if="item.time" class="chat-time">{{ item.time }}</span>
            <strong v-if="item.type === 'chat'">{{ item.name }}</strong>
            <span>{{ item.content }}</span>
          </p>
        </div>
        <section v-if="isOwner" class="mic-panel">
          <header><strong>连麦申请</strong><span>{{ pendingMic.length }} 条待处理</span></header>
          <p v-if="!pendingMic.length" class="mic-empty">暂无待处理申请。</p>
          <div v-for="request in pendingMic" :key="request.id" class="mic-request">
            <span>用户 {{ request.userId }}</span>
            <div>
              <button class="mic-approve" @click="handleMic(request, true)">通过</button>
              <button class="mic-reject" @click="handleMic(request, false)">拒绝</button>
            </div>
          </div>
          <p class="mic-disclaimer">仅处理连麦申请，不建立音视频媒体通道。</p>
        </section>
        <form class="chat-input" @submit.prevent="sendMessage">
          <input v-model="draft" maxlength="200" placeholder="说点什么…" aria-label="发送聊天消息" :disabled="!connected" />
          <button class="primary-button" type="submit" :disabled="!connected || !draft.trim()">发送</button>
        </form>
      </aside>
    </section>
  </template>
</template>

<style scoped>
.live-layout { display: grid; grid-template-columns: minmax(0, 1fr) 340px; gap: 24px; font-variant-numeric:tabular-nums; }
.live-stage { min-width: 0; }
.live-player { position: relative; aspect-ratio: 16 / 9; width: 100%; border-radius: var(--radius-panel); overflow: hidden; background: var(--surface-canvas); border: 1px solid var(--border-subtle); }
.live-player video { width: 100%; height: 100%; }
.live-flag { position: absolute; left: 14px; top: 14px; display: inline-flex; align-items: center; gap: 6px; padding: 4px 10px; border-radius: 20px; background: var(--live); color: #fff; font-size: 9px; font-weight: 600; letter-spacing: .08em; }
.live-flag i { width: 5px; height: 5px; border-radius: 50%; background: #fff; animation: flagPulse 1.6s ease-in-out infinite; }
@keyframes flagPulse { 0%,100% { opacity: 1; } 50% { opacity: .35; } }
.live-player.placeholder { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 9px; color: var(--muted); text-align: center; padding: 24px; }
.placeholder-icon { display: flex; align-items: center; justify-content: center; width: 68px; height: 68px; border-radius: 50%; background: var(--surface); border: 1px solid var(--line); color: var(--muted); }
.live-player.placeholder strong { font-size: 16px; color: var(--text); }
.live-player.placeholder p { font-size: 11px; line-height: 1.9; max-width: 420px; }
.live-header { display: flex; align-items: flex-end; justify-content: space-between; gap: 18px; margin-top: 18px; }
.live-header h1 { font-size: 24px; margin-top: 6px; }
.live-actions { display: flex; align-items: center; flex-wrap: wrap; justify-content: flex-end; gap: 8px; }
.secondary-button.compact { min-height: 32px; padding: 0 13px; font-size: 10px; gap: 6px; }
.mic-note { margin-top: 12px; color: var(--muted); font-size: 10px; line-height: 1.8; }
.live-meta { display: flex; align-items: center; flex-wrap:wrap; gap: 7px; font-size: 11px; color: var(--muted); margin-top: 9px; }
.live-meta .dot { color: var(--line); }
.host-avatar { display: inline-flex; align-items: center; justify-content: center; width: 19px; height: 19px; border-radius: 50%; background: var(--accent-soft); border: 1px solid var(--accent-line); color: var(--primary); }
.live-chat { display: flex; flex-direction: column; min-width:0; height: calc(100dvh - 220px); min-height: 420px; background: var(--surface-elevated); border: 1px solid var(--border-subtle); border-radius: var(--radius-panel); overflow: hidden; }
.live-chat header { display: flex; align-items: center; justify-content: space-between; padding: 15px 16px; border-bottom: 1px solid var(--line); }
.live-chat header strong { font-size: 13px; }
.live-chat header span { font-size: 10px; color: var(--muted); }
.chat-list { flex: 1; overflow-y: auto; padding: 14px 16px; display: flex; flex-direction: column; gap: 9px; }
.chat-empty { font-size: 11px; color: var(--muted); text-align: center; margin-top: 30px; }
.chat-item { font-size: 11px; line-height: 1.8; color: var(--text); overflow-wrap:anywhere; padding:8px 10px; border-radius:var(--radius-md); background:var(--input-bg); }
.chat-item strong { color: var(--primary); margin-right: 6px; font-weight: 600; }
.chat-item.notice { color: var(--muted); font-style: italic; }
.chat-item.mine { color: var(--text); }
.chat-time { color: var(--subdued); font-size: 9px; margin-right: 7px; }
.chat-input { display: flex; gap: 8px; padding: 12px; border-top: 1px solid var(--line); }
.chat-input input { flex: 1; min-width: 0; background: var(--input-bg); border: 1px solid var(--line); border-radius: 8px; padding: 10px 12px; color: var(--text); font-size: 11px; }
.chat-input .primary-button { min-height: 38px; padding: 0 16px; font-size: 11px; }
.mic-panel { border-top: 1px solid var(--line); padding: 12px 14px; background: var(--input-bg); }
.mic-panel > header { padding: 0 0 9px; border: 0; }
.mic-panel > header strong { font-size: 11px; }
.mic-panel > header span { font-size: 9px; }
.mic-empty, .mic-disclaimer { color: var(--muted); font-size: 9px; line-height: 1.8; }
.mic-request { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 7px 0; border-top: 1px solid var(--line); color: var(--text); font-size: 10px; }
.mic-request > div { display: flex; gap: 6px; }
.mic-approve, .mic-reject { border-radius: 5px; padding: 5px 9px; font-size: 9px; }
.mic-approve { background: var(--success-bg); color: var(--success-text); }
.mic-reject { background: var(--danger-bg); color: var(--danger); }
.mic-disclaimer { margin-top: 7px; }
@media (max-width: 960px) { .live-layout { grid-template-columns: 1fr; } .live-chat { height: 420px; } }
.live-header>div{min-width:0}.live-header h1{overflow-wrap:anywhere}.live-flag.off{background:var(--surface-elevated);color:var(--muted)}.chat-list{min-height:0;overscroll-behavior:contain}.live-layout :is(button,a,input):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}.chat-input input:focus{border-color:var(--primary);box-shadow:0 0 0 3px var(--accent-soft)}
@media(max-width:720px){.live-layout{gap:20px}.live-header{flex-direction:column;align-items:flex-start}.live-actions{justify-content:flex-start}.live-header h1{font-size:22px}.live-player.placeholder{aspect-ratio:auto;min-height:240px;padding:24px 18px}.live-chat{height:440px}.chat-input{padding:10px;gap:6px}.chat-input input{padding:10px;font-size:16px}.chat-input .primary-button{padding-inline:12px}}
@media(prefers-reduced-motion:reduce){.live-flag i{animation:none}}
</style>
