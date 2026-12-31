import type { AiChatRequest, AiChatResponse, AiQuestion, AiVersion, GuestTurn, MediaCard } from './interfaces';
import { readCards } from './mediaCards';

export interface Message {
  questionId?: string;
  requestId?: string;
  adopted?: boolean;
  selected?: boolean;
  waiting?: 'generating' | 'unknown';
  checking?: boolean;
  revision?: number;
  legacy?: boolean;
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

export function completed(item: Message) {
  return !!item.data && !!item.content && !item.failed && !item.cancelled && !item.pending && !item.waiting
    && item.data.queryStatus !== 'generation_failed' && item.data.queryStatus !== 'unavailable';
}

export function adopt(items: Message[], answer: Message) {
  for (const item of items) if (item.turnId === answer.turnId) item.adopted = item.key === answer.key;
}

export function applyVersion(item: Message, version: AiVersion, sessionId: string) {
  item.requestId = version.requestId;
  item.traceId = version.traceId;
  item.questionId = version.questionId;
  item.request = version.snapshot ? { ...version.snapshot, sessionId } : undefined;
  item.content = version.content || item.content;
  item.waiting = version.status === 'unknown' || version.status === 'generating' ? version.status : undefined;
  item.cancelled = version.status === 'cancelled';
  item.feedback = version.helpful == null ? undefined : !!version.helpful;
  const status = version.data?.queryStatus || version.queryStatus;
  item.failed = version.status === 'failed' || status === 'generation_failed' || status === 'unavailable';
  item.data = version.data && !item.waiting && !item.cancelled ? {
    ...version.data, answer: item.content, citations: version.data.citations || [],
    traceId: version.traceId || version.data.traceId, mediaCards: readCards(version.data.mediaCards),
  } : undefined;
  item.adopted = completed(item) && !!version.adopted;
  item.notice = item.failed ? '这版回答未完成，已保留现有内容。' : undefined;
}

export function historyMessages(groups: AiQuestion[], sessionId: string, next: () => number) {
  const messages: Message[] = [];
  for (const group of groups) {
    const turnId = next();
    messages.push({ key: turnId, role: 'user', content: group.question });
    const answers = group.versions.map(version => {
      const answer: Message = { key: next(), role: 'assistant', content: '', turnId, question: group.question };
      applyVersion(answer, { ...version, questionId: group.questionId }, sessionId);
      return answer;
    });
    const current = answers.find(item => item.waiting) || answers.find(item => item.adopted) || answers.at(-1);
    if (current) current.selected = true;
    messages.push(...answers);
  }
  return messages;
}

// 只从当前分支已采用的完整问答构造上下文，排除重试问题本身及后续轮次。
export function guestTurns(items: Message[], before?: number) {
  const turns = new Map<string, GuestTurn>();
  for (const item of items) {
    if (item.role === 'user' && item.key === before) break;
    const { request, questionId, content } = item;
    if (!request || !questionId || !item.adopted || !completed(item) || content.length > 16000) continue;
    const { question, trackId, albumId, creatorId } = request;
    turns.set(questionId, { questionId, question, answer: content, status: 'completed', trackId, albumId, creatorId });
  }
  return [...turns.values()].slice(-6);
}

export function sanitize(text: string) {
  return text.replace(/\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+/g, '[已隐藏凭据]')
    .replace(/((?:密码|验证码|密钥|token|api[_ -]?key)(?:是|为|[：:=]|\s)+)[^\s，,；;。]+/gi, '$1[已隐藏凭据]');
}

export interface PendingChat {
  sessionId: string;
  requestId: string;
  question: string;
  draft: string;
  updatedAt: string;
  traceId?: string;
  questionId?: string;
}

// 标签关闭后清除待核对记录，不存登录凭据或附带的游客历史。
export function chatJournal(scope: string) {
  const prefix = 'bookworm.ai-pending.v1:' + scope + ':';
  return {
    save(value: PendingChat) {
      try {
        sessionStorage.setItem(prefix + value.sessionId, JSON.stringify(value));
        return true;
      } catch { return false; }
    },
    remove(id: string, requestId?: string) {
      try {
        const key = prefix + id;
        if (!requestId || JSON.parse(sessionStorage.getItem(key) || 'null')?.requestId === requestId) sessionStorage.removeItem(key);
      } catch { /* 留待下次核对 */ }
    },
    list() {
      const result: PendingChat[] = [];
      try {
        for (const key of Object.keys(sessionStorage)) {
          if (!key.startsWith(prefix)) continue;
          const item = JSON.parse(sessionStorage.getItem(key) || 'null');
          if (item && key === prefix + item.sessionId && typeof item.question === 'string' && typeof item.draft === 'string'
            && [item.sessionId, item.requestId].every(id => typeof id === 'string' && /^[a-zA-Z0-9_-]{1,100}$/.test(id))) result.push(item);
        }
      } catch { /* 不使用损坏记录发起写请求 */ }
      return result.sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt));
    },
  };
}
