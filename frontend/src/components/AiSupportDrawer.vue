<script setup lang="ts">
import { nextTick, ref } from 'vue';
import { aiService } from '../api';
import type { AiChatResponse, AiCitation } from '../api/ai/interfaces';
import { isDemoMode } from '../config';
import AppIcon from './AppIcon.vue';

interface Message {
  key: string;
  role: 'user' | 'assistant';
  content: string;
  citations?: AiCitation[];
  retrievalMode?: string;
  hydeUsed?: boolean;
  toolsUsed?: string[];
  traceId?: string;
  question?: string;
}

const open = ref(false);
const input = ref('');
const sending = ref(false);
const messages = ref<Message[]>([]);
const listEl = ref<HTMLElement>();
const sessionId = ref(`web-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`);
const feedbackSent = ref<Record<string, boolean>>({});

const toolLabel: Record<string, string> = {
  getMyOrders: '已查询你的订单',
  getVipStatus: '已查询会员状态',
  searchAlbums: '已搜索相关专辑',
  getAlbumBrief: '已读取专辑信息',
};

async function send() {
  const question = input.value.trim();
  if (!question || sending.value) return;
  if (isDemoMode) {
    messages.value.push({ key: `u-${Date.now()}`, role: 'assistant', content: '当前为离线体验，AI 客服尚未连接。' });
    input.value = '';
    return;
  }

  messages.value.push({ key: `u-${Date.now()}`, role: 'user', content: question });
  input.value = '';
  sending.value = true;
  scrollToBottom();

  try {
    const response = await aiService.chat({ sessionId: sessionId.value, question });
    const data: AiChatResponse = response.data;
    messages.value.push({
      key: `a-${Date.now()}`,
      role: 'assistant',
      content: data.answer,
      citations: data.citations,
      retrievalMode: data.retrievalMode,
      hydeUsed: data.hydeUsed,
      toolsUsed: data.toolsUsed,
      traceId: data.traceId,
      question,
    });
  } catch (failure) {
    messages.value.push({
      key: `e-${Date.now()}`,
      role: 'assistant',
      content: failure instanceof Error ? failure.message : '客服暂时不可用，请稍后再试。',
    });
  } finally {
    sending.value = false;
    scrollToBottom();
  }
}

async function rate(message: Message, helpful: boolean) {
  if (!message.traceId || feedbackSent.value[message.traceId]) return;
  try {
    await aiService.feedback({
      traceId: message.traceId,
      question: message.question || '',
      answerDigest: message.content.slice(0, 200),
      helpful,
    });
    feedbackSent.value = { ...feedbackSent.value, [message.traceId]: true };
  } catch {
    feedbackSent.value = { ...feedbackSent.value, [message.traceId]: true };
  }
}

async function copyAnswer(content: string) {
  try { await navigator.clipboard.writeText(content); } catch { /* 忽略复制失败 */ }
}

function scrollToBottom() {
  void nextTick(() => {
    if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight;
  });
}
</script>

<template>
  <button class="ai-fab" aria-label="打开 AI 客服" @click="open = !open">
    <AppIcon :name="open ? 'X' : 'MessageCircle'" :size="22" />
  </button>

  <Transition name="ai-drawer">
    <section v-if="open" class="ai-panel" role="dialog" aria-label="AI 客服">
      <header>
        <div><strong><i class="online-dot"></i>AI 客服</strong><small>基于平台 FAQ 与你的账号数据回答</small></div>
        <button class="icon-button" aria-label="关闭" @click="open = false"><AppIcon name="X" :size="17" /></button>
      </header>

      <div ref="listEl" class="ai-messages">
        <p v-if="!messages.length" class="ai-hint">你好，可以问我会员权益、订单状态或专辑信息。</p>
        <article v-for="message in messages" :key="message.key" class="ai-message" :class="message.role">
          <p class="ai-content">{{ message.content }}</p>
          <p v-if="message.toolsUsed?.length" class="ai-tools">
            <span v-for="tool in message.toolsUsed" :key="tool">{{ toolLabel[tool] || tool }}</span>
          </p>
          <details v-if="message.citations?.length" class="ai-citations">
            <summary>参考 {{ message.citations.length }} 条知识</summary>
            <p v-for="(citation, index) in message.citations" :key="index">{{ citation.title || '知识片段' }}：{{ citation.snippet }}</p>
          </details>
          <p v-if="message.retrievalMode === 'keyword'" class="ai-mode">当前为关键词检索</p>
          <p v-if="message.hydeUsed" class="ai-mode">已启用二次检索</p>
          <div v-if="message.role === 'assistant' && message.traceId" class="ai-actions">
            <button @click="copyAnswer(message.content)">复制</button>
            <button :disabled="feedbackSent[message.traceId]" @click="rate(message, true)">有帮助</button>
            <button :disabled="feedbackSent[message.traceId]" @click="rate(message, false)">没帮助</button>
          </div>
        </article>
      </div>

      <form class="ai-input" @submit.prevent="send">
        <input v-model="input" maxlength="500" placeholder="输入你的问题…" aria-label="输入问题" :disabled="sending" />
        <button class="primary-button" type="submit" :disabled="sending || !input.trim()">{{ sending ? '回答中…' : '发送' }}</button>
      </form>
    </section>
  </Transition>
</template>

<style scoped>
.ai-fab { position: fixed; right: 26px; bottom: calc(var(--player) + 26px); width: 52px; height: 52px; border-radius: 50%; background: var(--primary); color: var(--on-primary); display: flex; align-items: center; justify-content: center; box-shadow: 0 8px 28px rgba(0, 0, 0, .45); z-index: 130; transition: transform .18s, background .18s; }
.ai-fab:hover { background: var(--primary-hover); transform: scale(1.04); }
.ai-panel { position: fixed; right: 26px; bottom: calc(var(--player) + 90px); width: 360px; max-height: min(620px, 70vh); display: flex; flex-direction: column; background: var(--surface); border: 1px solid var(--line); border-radius: 16px; box-shadow: 0 24px 70px rgba(0, 0, 0, .55); z-index: 130; overflow: hidden; }
.ai-panel header { display: flex; align-items: center; justify-content: space-between; padding: 15px 16px; border-bottom: 1px solid var(--line); }
.ai-panel header strong { display: flex; align-items: center; gap: 7px; font-size: 13px; }
.online-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--primary); box-shadow: 0 0 8px rgba(30, 215, 96, .6); }
.ai-panel header small { display: block; margin-top: 4px; font-size: 9px; color: var(--muted); }
.ai-messages { flex: 1; overflow-y: auto; padding: 14px; display: flex; flex-direction: column; gap: 12px; }
.ai-hint { align-self: center; max-width: 86%; padding: 6px 12px; border-radius: 20px; background: var(--raised); font-size: 10px; color: var(--muted); line-height: 1.8; text-align: center; margin: 16px 0; }
.ai-message { max-width: 92%; padding: 11px 13px; border-radius: 12px; background: var(--raised); }
.ai-message.user { align-self: flex-end; background: var(--success-bg); border: 1px solid var(--accent-line); border-top-right-radius: 4px; color: var(--success-text); }
.ai-message.assistant { align-self: flex-start; border: 1px solid var(--line); border-top-left-radius: 4px; }
.ai-content { font-size: 12px; line-height: 1.9; color: var(--text); white-space: pre-wrap; word-break: break-word; }
.ai-tools { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
.ai-tools span { font-size: 9px; color: var(--primary); background: var(--accent-soft); border: 1px solid var(--accent-line); border-radius: 20px; padding: 3px 8px; }
.ai-citations { margin-top: 9px; font-size: 10px; color: var(--muted); }
.ai-citations summary { cursor: pointer; color: var(--text); }
.ai-citations p { margin-top: 6px; line-height: 1.8; }
.ai-mode { display: inline-flex; align-items: center; gap: 5px; margin-top: 8px; padding: 3px 8px; border-radius: 6px; background: var(--warning-bg); font-size: 9px; color: var(--warning); }
.ai-actions { display: flex; gap: 12px; margin-top: 9px; padding-top: 8px; border-top: 1px solid var(--line); }
.ai-actions button { font-size: 9px; color: var(--muted); }
.ai-actions button:hover { color: var(--primary); }
.ai-input { display: flex; gap: 8px; padding: 12px; border-top: 1px solid var(--line); }
.ai-input input { flex: 1; min-width: 0; background: var(--input-bg); border: 1px solid var(--line); border-radius: 8px; padding: 9px 11px; color: var(--text); font-size: 11px; }
.ai-input .primary-button { min-height: 36px; padding: 0 14px; font-size: 11px; }
.ai-drawer-enter-active, .ai-drawer-leave-active { transition: opacity .18s, transform .18s; }
.ai-drawer-enter-from, .ai-drawer-leave-to { opacity: 0; transform: translateY(10px); }
@media (max-width: 720px) {
  .ai-panel { right: 10px; left: 10px; bottom: 138px; width: auto; max-height: 72vh; }
  .ai-fab { right: 14px; bottom: 148px; width: 46px; height: 46px; }
}
</style>
