<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { failureDetail, messages, type Attempt, type Clear, type Review, type Snapshot } from '../api/study';
import { useStudySession } from '../stores/studySession';
import { useStudySync } from '../stores/studySync';
import { useAuthStore } from '../stores/auth';
import { studyOfflineSync } from '../config';

const props = defineProps<{ section: 'reviews' | 'attempts' | 'manage' }>();
const emit = defineEmits<{ practice: [row: Review]; back: [] }>();
const study = useStudySession(), sync = useStudySync(), auth = useAuthStore();
const titles = { reviews: '错句本', attempts: '听写记录', manage: '学习数据' };
const states = { PENDING: '待复习', REVIEWING: '复习中', MASTERED: '已掌握' };
const reviews = ref<Review[]>([]), attempts = ref<Attempt[]>([]);
const cursor = ref<string | null>(), loading = ref(false), error = ref(''), info = ref('');
const confirm = ref<Review | 'TRACK' | 'ACCOUNT'>();
const locked = computed(() => loading.value || sync.working || study.busy);
const belongs = (r: Review) => r.trackId === study.track && r.revisionId === study.revision && study.ready;
const groups = ['independent', 'revealed'] as const;
function score(s?: Attempt['score']) {
  return s?.referenceLength ? (100 * s.numerator / s.referenceLength).toFixed(2) + '%' : '—';
}
let generation = 0;
function report(e: unknown) {
  const d = failureDetail(e);
  error.value = d ? messages[d.errorType] : e instanceof Error ? e.message : '暂时无法读取学习数据。';
}
async function load(more = false) {
  const version = ++generation;
  if (!more) { reviews.value = []; attempts.value = []; cursor.value = null; }
  loading.value = true; error.value = '';
  try {
    const api = sync.client();
    if (props.section === 'reviews') {
      const page = await api.reviews(cursor.value || undefined);
      if (version !== generation) return;
      reviews.value.push(...page.items); cursor.value = page.nextCursor;
    } else if (props.section === 'attempts') {
      const page = await api.attempts(cursor.value || undefined);
      if (version !== generation) return;
      attempts.value.push(...page.items); cursor.value = page.nextCursor;
    }
  } catch (e) { if (version === generation) report(e); }
  finally { if (version === generation) loading.value = false; }
}
async function action(row?: Review) {
  if (locked.value) return;
  const target = confirm.value;
  if (!target && !row) return;
  const trackId = row?.trackId ?? (typeof target === 'object' ? target.trackId : study.track);
  const version = generation;
  const requestId = crypto.randomUUID();
  loading.value = true; error.value = ''; info.value = '';
  try {
    if (!navigator.onLine) throw new Error('请联网后再操作。');
    const state: Snapshot = await sync.client().snapshot(trackId);
    if (version !== generation) return;
    const { accountEpoch, trackEpoch } = state;
    const base = { requestId, accountEpoch, trackEpoch, trackId };
    let result;
    if (row) {
      if (!state.availability.available || state.availability.currentRevisionId !== row.revisionId)
        throw new Error('该句已不可用，请刷新错句本。');
      result = await sync.write({ operation: 'REVIEW', data: { ...base, cueIndex: row.cueIndex,
        revisionId: row.revisionId, action: row.mastery === 'MASTERED' ? 'REVIEW' : 'MASTER' } });
    } else if (typeof target === 'object') {
      result = await sync.submit(requestId, trackId, api => api.remove(target.id, { ...base, confirmed: true }));
    } else if (target) {
      const data: Clear = target === 'ACCOUNT' ? { requestId, accountEpoch, scope: target, confirmed: true }
        : { ...base, scope: target, confirmed: true };
      result = await sync.submit(requestId, target === 'TRACK' ? trackId : undefined, api => api.clear(data), undefined, target);
    }
    if (version !== generation) return;
    confirm.value = undefined;
    info.value = result ? '账号记录已更新。' : '等待服务端确认，请在学习数据中核对。';
    if (result && props.section === 'reviews') await load();
  } catch (e) { if (version === generation) report(e); }
  finally { if (version === generation) loading.value = false; }
}
watch([() => props.section, () => auth.sessionRevision, () => auth.profile?.id, () => study.track], () => {
  confirm.value = undefined; info.value = ''; void load();
}, { immediate: true });
onBeforeUnmount(() => generation++);
</script>

<template>
  <section class="history" :aria-label="titles[section]">
    <header><strong>{{ titles[section] }}</strong><button @click="emit('back')">返回练习</button></header>
    <p v-if="error" role="alert">{{ error }} <button :disabled="locked" @click="load()">重新读取</button></p>
    <p v-if="info" role="status">{{ info }}</p>
    <div v-if="confirm" class="confirm" role="alert">
      <p v-if="typeof confirm==='object'">移除声音 {{ confirm.trackId }} 的第 {{ confirm.cueIndex+1 }} 句？已有听写成绩会保留。</p>
      <p v-else>确认清除{{ confirm==='ACCOUNT'?'整个账号':'当前声音' }}的进度、成绩、错句、学习统计和本机待交项？普通收听记录会保留。此操作无法撤销。</p>
      <button :disabled="locked" @click="confirm=undefined">取消</button>
      <button class="danger" :disabled="locked" @click="action()">{{ typeof confirm==='object'?'确认移除':'确认清除' }}</button>
    </div>
    <template v-else-if="section==='reviews'">
      <article v-for="r in reviews" :key="r.id">
        <strong>{{ r.trackId===study.track?'当前声音':'声音 '+r.trackId }} · 第 {{ r.cueIndex+1 }} 句</strong>
        <small>{{ states[r.mastery] }}{{ r.automatic?' · 自动收录':'' }}{{ r.favorite?' · 收藏':'' }}</small>
        <p>错误 {{ r.errors }} 次 · 连续独立满分 {{ r.streak }} 次</p>
        <p v-if="!r.availability.available">{{ r.availability.errorType ? messages[r.availability.errorType] : '暂不可练习' }}</p>
        <template v-else>
          <button v-if="belongs(r)" :disabled="locked" @click="emit('practice',r)">重新听写</button>
          <RouterLink v-else :to="'/track/'+r.trackId" @click="study.stop">打开声音后复习</RouterLink>
          <button :disabled="locked" @click="action(r)">{{ r.mastery==='MASTERED'?'继续复习':'标为掌握' }}</button>
        </template>
        <button :disabled="locked" @click="confirm=r">移除</button>
      </article>
      <p v-if="!loading&&!error&&!reviews.length&&!cursor">还没有错句或收藏。</p>
    </template>
    <template v-else-if="section==='attempts'">
      <small>明细保留 365 天。每句的累计成绩按是否看过答案分别统计。</small>
      <article v-for="a in attempts" :key="a.requestId">
        <strong>声音 {{ a.trackId }} · 第 {{ a.cueIndex+1 }} 句 · {{ a.accuracy.toFixed(2) }}%</strong>
        <small>{{ new Date(a.score.submittedAt).toLocaleString('zh-CN') }} · {{ a.score.answerRevealed?'看过答案':'独立听写' }}</small>
        <template v-for="g in groups" :key="g">
          <p v-if="a[g]?.count">{{ g==='independent'?'独立':'看过答案' }} {{ a[g]?.count }} 次<br>
            首次 {{ score(a[g]?.first) }} · 最近 {{ score(a[g]?.latest) }} · 最佳 {{ score(a[g]?.best) }}</p>
        </template>
      </article>
      <p v-if="!loading&&!error&&!attempts.length&&!cursor">还没有听写记录。</p>
    </template>
    <template v-else>
      <small>{{ studyOfflineSync?'本机最多保留 500 条待交项，7 天后过期。离线成绩按服务器首次受理日统计。':'离线补传未开启，仅核对在线操作。' }}</small>
      <p v-if="sync.warning" role="alert">{{ sync.warning }}</p>
      <button :disabled="locked" @click="sync.reconcile(true)">{{ sync.working?'正在核对…':'核对待处理项（'+sync.rows.length+'）' }}</button>
      <article v-for="row in sync.rows" :key="row.id">
        <strong>{{ row.trackId?'声音 '+row.trackId:'整个账号' }} · {{ row.erase?'清除':row.item?.operation==='ATTEMPT'?'听写':row.item?.operation==='PROGRESS'?'进度':row.item?'错句':'操作' }}</strong>
        <small>{{ new Date(row.at).toLocaleString('zh-CN') }} · {{ row.id }}</small>
        <p>{{ row.message }}</p>
        <button v-if="row.status==='blocked'" :disabled="locked" @click="sync.discard(row.id)">丢弃本机失败项</button>
      </article>
      <strong>清除学习记录</strong>
      <button class="danger" :disabled="locked||!study.track" @click="confirm='TRACK'">清除当前声音</button>
      <button class="danger" :disabled="locked||!study.track" @click="confirm='ACCOUNT'">清除整个账号的学习记录</button>
      <small v-if="!study.track">请先载入声音以核对账号清除版本。</small>
    </template>
    <p v-if="loading" role="status">正在处理…</p>
    <button v-else-if="cursor&&!confirm" :disabled="locked" @click="load(true)">加载更多</button>
  </section>
</template>

<style scoped>
.history{display:grid;gap:12px;min-width:0}
header{display:flex;justify-content:space-between;align-items:center}
article,.confirm{background:var(--surface-elevated);border:1px solid var(--line);padding:12px;border-radius:12px}
article small,article strong{display:block}
p{margin:6px 0;line-height:1.7}
button,a{margin:3px 4px 0 0}
.history .danger{color:var(--text);border-color:#ce6659}
small{color:var(--muted)}
</style>
