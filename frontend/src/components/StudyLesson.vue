<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue';
import AppIcon from './AppIcon.vue';
import StudyHistory from './StudyHistory.vue';
import { useStudySession, modes } from '../stores/studySession';
import { useStudySync } from '../stores/studySync';
import { usePlayerStore } from '../stores/player';
import { useAuthStore } from '../stores/auth';
import { formatTime } from '../utils/storage';
import type { Mode, Review } from '../api/study';

const study = useStudySession(), sync = useStudySync(), player = usePlayerStore(), auth = useAuthStore();
const list = ref<'reviews' | 'attempts' | 'manage'>();
const position = computed(() => study.current);
const writing = computed(() => study.mode === 'DICTATION' || study.mode === 'REVIEW');
const locked = computed(() => study.busy || sync.working || study.loading || !!study.conflict);
const completed = computed(() => position.value.completedRanges.some(r => r.startIndex <= position.value.cueIndex && position.value.cueIndex <= r.endIndex));
const choices: Mode[] = ['LISTENING','DICTATION','REPEAT'];
function choose(mode: Mode) { list.value = undefined; study.changeMode(mode); }
function show(section: typeof list.value) {
  study.stop(); list.value = section;
  if (!section && !study.ready) void study.load();
}
async function practice(row: Review) {
  await study.load();
  if (!row.availability.available || row.revisionId !== study.revision || row.trackId !== study.track) return;
  choose('REVIEW'); study.select(row.cueIndex);
}
function rangeChanged() {
  position.value.cueIndex = position.value.startIndex;
  study.rounds = 0;
  void study.save();
}
onMounted(() => { void study.load(); });
onBeforeUnmount(study.stop);
watch(() => auth.sessionRevision, () => { list.value = undefined; });
watch(() => sync.revision, () => { if (!study.busy && !study.running && !list.value) void study.load(); });
</script>

<template>
  <div class="lesson" :aria-busy="study.loading">
    <div class="lesson-title"><strong>{{ player.chapter?.title || '逐句练习' }}</strong>
      <small>{{ auth.isAuthenticated ? '当前账号' : '仅本机' }}</small></div>
    <nav aria-label="练习方式">
      <button v-for="item in choices" :key="item" :disabled="locked" :aria-pressed="!list && study.mode===item" @click="choose(item)">{{ modes[item] }}</button>
      <button v-if="auth.isAuthenticated" :aria-pressed="list==='reviews'" @click="show('reviews')">错句本</button>
    </nav>
    <div v-if="study.error" class="problem" role="alert">
      {{ study.error }}
      <template v-if="study.conflict">
        <p>本机第 {{ position.cueIndex+1 }} 句，账号第 {{ study.conflict.cueIndex+1 }} 句。</p>
        <button @click="study.load">读取账号进度</button>
      </template>
      <button v-else :disabled="study.loading" @click="study.load">重新读取</button>
    </div>
    <StudyHistory v-if="list && auth.isAuthenticated" :section="list" @practice="practice" @back="show(undefined)" />
    <p v-else-if="study.loading" role="status">正在核对字幕与进度…</p>
    <template v-else-if="study.ready">
      <div v-if="study.mode==='REPEAT'" class="options">
        <label>起始句<select v-model.number="position.startIndex" :disabled="locked||study.running" @change="rangeChanged">
          <option v-for="(_,i) in study.cues" :key="i" :value="i" :disabled="i>position.endIndex">第 {{ i+1 }} 句</option>
        </select></label>
        <label>结束句<select v-model.number="position.endIndex" :disabled="locked||study.running" @change="rangeChanged">
          <option v-for="(_,i) in study.cues" :key="i" :value="i" :disabled="i<position.startIndex">第 {{ i+1 }} 句</option>
        </select></label>
        <label>复读次数<select v-model.number="position.repeatCount" :disabled="locked||study.running" @change="rangeChanged">
          <option v-for="n in Array.from(new Set([1,3,5,-1,position.repeatCount]))" :key="n" :value="n">{{ n===-1?'无限循环':n+' 次' }}</option>
        </select></label>
        <label>句间停顿<select v-model.number="position.intervalMs" :disabled="locked||study.running" @change="rangeChanged">
          <option v-for="ms in Array.from(new Set([0,1000,2000,position.intervalMs]))" :key="ms" :value="ms">{{ ms/1000 }} 秒</option>
        </select></label>
      </div>
      <div v-else class="step">
        <button :disabled="locked||position.cueIndex===0" @click="study.select(position.cueIndex-1)">上一句</button>
        <select :value="position.cueIndex" aria-label="选择字幕片段" :disabled="locked" @change="study.select(Number(($event.target as HTMLSelectElement).value))">
          <option v-for="(_,i) in study.cues" :key="i" :value="i">{{ i+1 }} / {{ study.cues.length }}</option>
        </select>
        <button :disabled="locked||position.cueIndex+1>=study.cues.length" @click="study.select(position.cueIndex+1)">下一句</button>
      </div>
      <div class="passage">
        <small>{{ modes[study.mode] }} · {{ formatTime(study.cue.startMs/1000) }} · {{ study.mode==='REPEAT' ? '本次已复读 '+study.rounds+' 轮' : completed?'已完成':'练习中' }}</small>
        <template v-if="!writing||study.revealed">
          <p v-for="(line,i) in study.cues.slice(position.startIndex,position.endIndex+1)" :key="i">{{ line.text }}</p>
        </template>
        <p v-else>先听这一句，再写下你听到的内容。</p>
        <button class="play" :disabled="locked&&!study.running" @click="study.play"><AppIcon :name="study.running?'Pause':'Play'" :size="17" />{{ study.running?'停止练习':study.mode==='REPEAT'?'播放选区':'播放本句' }}</button>
      </div>
      <template v-if="writing">
        <label>听写内容<textarea v-model="study.draft" rows="3" :readonly="!!study.comparison" autocomplete="off" spellcheck="false" placeholder="仅在本机对照，不上传原文或答案" /></label>
        <div v-if="!study.comparison" class="step">
          <button :disabled="study.revealed" @click="study.revealed=true">{{ study.revealed?'已看答案':'查看答案' }}</button>
          <button :disabled="locked||!study.draft.trim()||study.running" @click="study.grade">对照答案</button>
        </div>
        <div v-else class="result" role="status">
          <small>{{ study.comparison.counts.answerRevealed?'看过答案':'独立听写' }} · {{ study.confirmedScore!=null?'账号成绩':'本地自评' }}</small>
          <strong>{{ (study.confirmedScore ?? study.comparison.accuracy).toFixed(2) }}%</strong>
          <p>替换 {{ study.comparison.counts.substitutions }}　遗漏 {{ study.comparison.counts.deletions }}　多写 {{ study.comparison.counts.insertions }}</p>
          <span v-for="(diff,i) in study.comparison.differences" :key="i">{{ diff }}</span>
          <button :disabled="locked" @click="study.resetAnswer">再练一次</button>
        </div>
      </template>
      <div v-else class="step">
        <button :disabled="locked||study.running" @click="study.save('COMPLETED',true)">{{ study.mode==='REPEAT'?'确认选区完成':'标记完成' }}</button>
        <button v-if="auth.isAuthenticated" :disabled="locked||study.running" @click="study.review('FAVORITE')">收藏当前句</button>
      </div>
      <small v-if="study.mode==='REPEAT'">无限复读需主动确认完成。练习结束回到原收听位置。</small>
      <small v-if="!auth.isAuthenticated">本次练习只保留在此页面。登录后使用账号进度。</small>
    </template>
    <p v-if="study.notice" role="status">{{ study.notice }}</p>
    <footer v-if="auth.isAuthenticated">
      <button @click="show('attempts')">听写记录</button>
      <button @click="show('manage')">学习数据{{ sync.rows.length?' · '+sync.rows.length+' 条待处理':'' }}</button>
    </footer>
  </div>
</template>

<style scoped>
.lesson{display:grid;gap:14px;font-size:14px;line-height:1.55;overflow-wrap:anywhere;grid-template-columns:minmax(0,1fr)}
.lesson-title,.step,footer,nav{display:flex;align-items:center;justify-content:space-between;gap:6px}
.lesson-title strong{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.lesson small{font-size:13px;color:var(--muted);flex-shrink:0}
.lesson :deep(button),select,textarea{color:var(--text);font:inherit;background:var(--surface-elevated);border:1px solid var(--line);border-radius:10px;padding:8px;min-width:0;min-height:42px}
.lesson :deep(button){display:inline-flex;align-items:center;justify-content:center;gap:6px;cursor:pointer;font-weight:600}
.lesson :deep(button:disabled){cursor:default;opacity:.5}
.lesson :deep(button:enabled:hover){border-color:var(--text)}
.lesson :deep(:focus-visible){outline:2px solid var(--text);outline-offset:2px}
nav{flex-wrap:wrap}
nav button{flex:auto}
.lesson button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}
.lesson button.play{background:var(--accent,#1ed760);color:#071f12;border:0;border-radius:32px;padding:10px 18px;justify-self:start}
.passage,.result{display:grid;gap:12px;background:linear-gradient(155deg,#203e36,#172626);color:#fff;border-radius:12px;padding:16px}
.passage p{white-space:pre-line;font-size:18px;line-height:1.65;margin:0}
.passage small,.result small{color:#c5ded6}
.result strong{font-size:26px;font-variant-numeric:tabular-nums}
.result span,.problem{color:#ffcd9f}
.options{display:grid;grid-template-columns:1fr 1fr;gap:10px}
label{display:grid;gap:6px;min-width:0}
textarea{resize:vertical;min-height:100px}
footer{border-top:1px solid var(--line);padding-top:10px;flex-wrap:wrap}
.lesson footer button{border:none;background:none;color:var(--muted)}
@media(max-width:720px){.lesson :deep(button),select{min-height:44px}textarea,select{font-size:16px}}
</style>
