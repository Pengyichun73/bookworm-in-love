<script setup lang="ts">
import { computed, onScopeDispose, ref, watch } from 'vue';
import type { MediaCard } from '../../api/ai/interfaces';
import { resolveMediaUrl } from '../../utils/media';
import { useImageReveal } from '../../composables/useImageReveal';
import AppIcon from '../AppIcon.vue';
import { safeMediaCoverUrl } from '../../api/ai/mediaCards';

const props = defineProps<{ card: MediaCard; compact?: boolean }>();
const source = computed(() => props.card.coverStatus !== 'fallback' && safeMediaCoverUrl(props.card.coverUrl) ? resolveMediaUrl(props.card.coverUrl!) : '');
const { image, ready, failed, reveal, fail } = useImageReveal(() => source.value);
const timedOut = ref(false);
const coverStatus = computed(() => failed.value || timedOut.value ? 'fallback'
  : source.value && ready.value ? 'ready' : source.value || props.card.coverStatus === 'loading' ? 'loading' : 'fallback');
let timeout: ReturnType<typeof setTimeout> | undefined;
function clearTimeoutHandle() { clearTimeout(timeout); timeout = undefined; }
watch([source, () => props.card.coverStatus], () => {
  clearTimeoutHandle();
  timedOut.value = false;
  if (source.value || props.card.coverStatus === 'loading') timeout = setTimeout(() => { timedOut.value = true; }, 12000);
}, { immediate: true });
watch([ready, failed], () => { if (ready.value || failed.value) clearTimeoutHandle(); });
onScopeDispose(clearTimeoutHandle);
</script>

<template>
  <span class="ai-media-thumb" :class="[`is-${coverStatus}`, { compact }]">
    <AppIcon :name="card.kind === 'track' ? 'AudioLines' : 'Disc3'" :size="18" aria-hidden="true" />
    <img v-if="source && coverStatus !== 'fallback'" :key="source" ref="image" :src="source" :width="compact ? 40 : 58" :height="compact ? 40 : 58"
      :alt="`${card.title} 封面`" decoding="async" loading="lazy" referrerpolicy="no-referrer" @load="reveal" @error="fail" />
    <span v-if="!compact" class="thumb-type-dot">{{ card.kind === 'track' ? '声音' : '专辑' }}</span>
  </span>
</template>

<style scoped>
.ai-media-thumb { position: relative; display: grid; place-items: center; flex: 0 0 58px; width: 58px; height: 58px; overflow: hidden; border-radius: 6px; color: #b3b3b3; background: #242424; }
.ai-media-thumb.compact { flex-basis: 40px; width: 40px; height: 40px; }
.ai-media-thumb.is-fallback { background: linear-gradient(135deg,#303030,#1a1a1a); }
.ai-media-thumb img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; opacity: 0; transform: scale(1.04); transition: opacity 320ms ease, transform 320ms cubic-bezier(.3,0,.2,1); }
.ai-media-thumb.is-ready img { opacity: 1; transform: scale(1); }
.is-loading::after { content: ''; position: absolute; inset: 0; background: linear-gradient(90deg,#222 25%,#303030 50%,#222 75%); background-size: 200% 100%; animation: art-sweep 1.4s linear infinite; }
.thumb-type-dot { position: absolute; z-index: 1; right: 4px; bottom: 4px; padding: 1px 5px; border-radius: 3px; background: rgba(0,0,0,.72); font-size: 9px; font-weight: 700; color: #fff; }
@keyframes art-sweep { from { background-position: 200% 0; } to { background-position: 0 0; } }
@container ai-panel (max-width:419px) { .ai-media-thumb.compact { flex-basis: 36px; width: 36px; height: 36px; } }
@media(prefers-reduced-motion:reduce) { .is-loading::after { animation: none; } .ai-media-thumb img { transition: none; transform: none; } }
</style>
