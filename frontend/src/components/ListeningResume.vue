<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { useAuthStore } from '../stores/auth';
import { usePlayerStore } from '../stores/player';
import { chooseListeningPosition, useListeningProgressStore, type CloudPosition } from '../stores/listeningProgress';
import { formatTime } from '../utils/storage';
import { remainingListeningSeconds } from '../utils/playback';

const props = defineProps<{ album: ListeningAlbum; chapter: ListeningChapter }>();
const auth = useAuthStore();
const player = usePlayerStore();
const progress = useListeningProgressStore();
const cloud = ref<CloudPosition>({ record: null, status: 'local-only' });
const loading = ref(false);
let generation = 0;
let controller: AbortController | undefined;
const current = computed(() => String(player.album?.id) === String(props.album.id) && String(player.chapter?.id) === String(props.chapter.id));
const local = computed(() => progress.find(props.album.id, props.chapter.id));
const selected = computed(() => chooseListeningPosition(local.value, cloud.value.record));
const duration = computed(() => current.value && player.duration > 0 ? player.duration : props.chapter.duration);
const estimatedSpeed = computed(() => current.value ? player.speed : player.speedForAlbum(props.album.id));
const remaining = computed(() => remainingListeningSeconds(duration.value, current.value ? player.position : selected.value.position, estimatedSpeed.value));
const canUse = computed(() => progress.owner !== null && !props.chapter.locked && !player.loading && !loading.value);
const timestamp = (value: number | null) => value === null ? '更新时间未知' : new Date(value).toLocaleString('zh-CN');

async function load() {
  const request = ++generation;
  controller?.abort();
  controller = undefined;
  cloud.value = { record: null, status: 'local-only' };
  loading.value = false;
  if (current.value || props.album.demo || !auth.isAuthenticated || !auth.ready) return;
  const operation = new AbortController();
  controller = operation;
  loading.value = true;
  const result = await progress.readCloud(props.album.id, props.chapter.id, { signal: operation.signal });
  if (request !== generation) return;
  cloud.value = result;
  loading.value = false;
}
watch([() => props.album.id, () => props.chapter.id, () => auth.sessionRevision, () => auth.ready, () => auth.profile?.id, current], () => { void load(); }, { immediate: true });
onBeforeUnmount(() => { generation++; controller?.abort(); });

async function play(position?: number) {
  if (!canUse.value) return;
  if (current.value) {
    if (position !== undefined) player.seek(position);
    if (!player.playing) await player.toggle();
  } else await player.playAlbum(props.album, [{ ...props.chapter, resumePosition: position ?? selected.value.position }]);
}
</script>

<template>
  <section class="listening-resume" aria-label="恢复收听进度">
    <div class="resume-summary" role="status">
      <span v-if="progress.owner === null">正在确认账号，暂不恢复历史进度。</span>
      <span v-else-if="loading">正在比较当前账号的本机与云端进度…</span>
      <span v-else-if="current">当前进度 {{ formatTime(player.position) }}<template v-if="remaining !== null"> · 本曲预计还需 {{ formatTime(remaining) }}（{{ estimatedSpeed }}×）</template></span>
      <span v-else-if="selected.source !== 'start'">建议从{{ selected.source === 'local' ? '本机' : '云端' }} {{ formatTime(selected.position) }} 继续<template v-if="remaining !== null"> · 本曲预计还需 {{ formatTime(remaining) }}（{{ estimatedSpeed }}×）</template></span>
      <span v-else>暂无当前身份的可恢复进度，可从头播放。</span>
    </div>
    <p v-if="progress.storageError" class="resume-note">{{ progress.storageError }}</p>
    <p v-if="cloud.status === 'unavailable'" class="resume-note">云端进度暂不可用，未将请求失败当作零进度；可使用本机记录或从头播放。</p>
    <p v-if="!current && cloud.record && cloud.record.updatedAt === null && local" class="resume-note">云端缺少更新时间，暂优先本机；你仍可自行选择云端位置。</p>
    <div class="resume-actions"><button type="button" :disabled="!canUse" @click="play()">{{ current ? player.playing ? '正在收听' : '继续收听' : selected.source === 'start' ? '开始收听' : '按建议继续' }}</button><button type="button" :disabled="!canUse" @click="play(0)">从头播放</button><button v-if="cloud.status === 'unavailable'" type="button" :disabled="loading || player.loading" @click="load">重读云端</button></div>
    <div v-if="!current && (local || cloud.record)" class="resume-candidates">
      <p v-if="local"><span>{{ progress.owner === 'guest' ? '本机游客' : '本机 · 当前账号' }}：{{ formatTime(local.positionSeconds) }} · {{ timestamp(local.updatedAt) }}</span><button type="button" :disabled="!canUse" @click="play(local.positionSeconds)">用本机位置</button></p>
      <p v-if="cloud.record"><span>云端 · 当前账号：{{ formatTime(cloud.record.positionSeconds) }} · {{ timestamp(cloud.record.updatedAt) }}</span><button type="button" :disabled="!canUse" @click="play(cloud.record.positionSeconds)">用云端位置</button></p>
    </div>
    <p v-if="chapter.locked" class="resume-note">需先解锁本曲，恢复进度不会绕过播放权限。</p>
  </section>
</template>

<style scoped>
.listening-resume{margin:8px 0 16px;padding:14px 16px;border:1px solid var(--line);border-radius:12px;background:var(--surface-elevated);font-size:12px;line-height:1.7;font-variant-numeric:tabular-nums}.resume-summary{color:var(--text)}.resume-note{margin:8px 0;color:var(--muted)}.resume-actions{display:flex;align-items:center;flex-wrap:wrap;gap:8px;margin-top:10px}.listening-resume button{color:var(--text);padding:7px 12px;min-height:36px;border:1px solid var(--line);border-radius:999px;background:transparent;font-size:12px}.listening-resume button:disabled{opacity:.45;cursor:not-allowed}.listening-resume button:hover:not(:disabled){background:var(--surface-hover)}.listening-resume button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.resume-candidates{margin-top:10px;color:var(--muted)}.resume-candidates p{display:flex;align-items:center;gap:10px;justify-content:space-between;flex-wrap:wrap;margin:8px 0}.resume-candidates span{overflow-wrap:anywhere;min-width:0}
@media(max-width:720px){.listening-resume{padding:12px}.resume-candidates p{align-items:flex-start}.resume-candidates span{flex-basis:100%}}
</style>
