<script setup lang="ts">
import { computed } from 'vue';
import type { AiCitation } from '../../api/ai/interfaces';
import { usePlayerStore } from '../../stores/player';
import { positiveIdentity } from './navigation';
import { transcriptsService } from '../../api/transcripts';
import { onBeforeUnmount, ref } from 'vue';
import { useAuthStore } from '../../stores/auth';

defineProps<{ citations: AiCitation[] }>();
const player = usePlayerStore();
const auth = useAuthStore();
let disposed = false;
onBeforeUnmount(() => { disposed = true; });
const checking = ref(false);
const notice = ref('');
const currentTrack = computed(() => player.album?.demo ? null : Number(player.chapter?.id));
function timed(citation: AiCitation) {
  return positiveIdentity(citation.trackId) && typeof citation.startMs === 'number' && Number.isFinite(citation.startMs) && citation.startMs >= 0;
}
function canSeek(citation: AiCitation) {
  return timed(citation) && positiveIdentity(citation.revisionId) && currentTrack.value === citation.trackId && Number.isFinite(player.duration)
    && player.duration > 0 && citation.startMs! / 1000 < player.duration && !player.loading;
}
async function seek(citation: AiCitation) {
  if (!canSeek(citation) || checking.value) return;
  const session = auth.sessionRevision;
  checking.value = true; notice.value = '';
  try {
    if (citation.revisionId) {
      const current = await transcriptsService.published(citation.trackId!);
      if (current.data.available === false || current.data.revisionId !== citation.revisionId) throw new Error('字幕版本已变化，请重新查询，不定位旧引用。');
    }
    if (!disposed && auth.sessionRevision === session && canSeek(citation)) player.seek(citation.startMs! / 1000);
  } catch (failure) { notice.value = failure instanceof Error ? failure.message : '当前无法核对字幕版本'; }
  finally { checking.value = false; }
}
function time(value: number) {
  const seconds = Math.floor(value / 1000);
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}
</script>

<template>
  <details v-if="citations.length" class="citations"><summary>参考知识 · {{ citations.length }} 条</summary>
    <article v-for="(citation, index) in citations" :key="`${citation.chunkId}-${index}`"><strong>{{ citation.title || '知识片段' }}</strong><p>{{ citation.snippet }}</p>
      <div v-if="timed(citation)" class="timing"><span>{{ currentTrack === citation.trackId ? player.chapter?.title : `声音 #${citation.trackId}` }} · {{ time(citation.startMs!) }}</span><button v-if="canSeek(citation)" :disabled="checking" @click="seek(citation)">定位当前声音</button><RouterLink v-else :to="`/track/${citation.trackId}`">查看声音</RouterLink></div>
      <small v-if="timed(citation)">{{ citation.revisionId ? `引用字幕版本 ${citation.revisionId}，定位前会再次核对。` : '此历史引用没有版本信息，定位前请核对歌词。' }}查看声音不会自动播放。</small>
      <small v-else-if="citation.sourceKind === 'faq' && citation.revisionId">FAQ索引版本 {{ citation.revisionId }}，查询时已核对来源资格与有效版本。</small>
    </article>
    <p v-if="notice" role="status">{{ notice }}</p>
  </details>
</template>

<style scoped>
.citations{margin-top:10px;font-size:calc(12px * var(--font-scale,1));color:var(--muted)}summary{cursor:pointer}article{padding:11px 0;border-bottom:1px solid var(--line)}strong{color:var(--text);overflow-wrap:anywhere;font-size:calc(14px * var(--font-scale,1))}p{margin:7px 0 0;line-height:var(--body-leading,1.8);white-space:pre-wrap;overflow-wrap:anywhere}.timing{display:flex;gap:12px;align-items:center;flex-wrap:wrap;margin-top:9px;font-variant-numeric:tabular-nums}button,a{color:var(--primary);font-size:12px}small{display:block;font-size:12px;line-height:var(--body-leading,1.8);margin-top:7px}button:focus-visible,a:focus-visible,summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
