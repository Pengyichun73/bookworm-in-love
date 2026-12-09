<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { albumsService } from '../api';
const route = useRoute();
const card = ref<{ title: string; album: string; cover: string; label: string }>();
const error = ref('');
let version = 0;
onBeforeUnmount(() => { version++; });
watch(() => route.params.id, async value => {
  const request = ++version;
  card.value = undefined; error.value = '';
  const id = Number(value);
  if (!Number.isSafeInteger(id) || id < 1) { error.value = '声音编号无效'; return; }
  try {
    const { data } = await albumsService.getTrackDetail(id);
    if (request === version) card.value = { title: data.trackTitle, album: data.albumTitle, cover: data.coverUrl || '', label: data.accessLabel };
  } catch { if (request === version) error.value = '声音暂不可用或需要登录后查看'; }
}, { immediate: true });
</script>

<template><article class="embed-track"><template v-if="card"><img v-if="card.cover" :src="card.cover" alt="" /><div><small>恋上听书 · {{ card.label }}</small><h1>{{ card.title }}</h1><p>{{ card.album }}</p><a :href="`/track/${route.params.id}`" target="_blank" rel="noopener">打开平台收听 ↗</a></div></template><div v-else><p role="status">{{ error || '正在读取声音资料…' }}</p><a v-if="error" href="/search" target="_blank" rel="noopener">到平台搜索声音 ↗</a></div></article></template>

<style scoped>
.embed-track{box-sizing:border-box;display:flex;align-items:center;gap:16px;padding:20px;min-height:160px;max-width:100%;overflow:hidden;background:var(--surface-base);color:var(--text);border-radius:12px}.embed-track img{width:72px;height:72px;object-fit:cover;border-radius:6px}.embed-track>div{min-width:0}.embed-track h1{font-size:18px;margin:10px 0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.embed-track small,.embed-track p{font-size:11px;color:var(--muted)}.embed-track a{display:inline-block;margin-top:12px;font-size:12px;color:var(--primary)}.embed-track a:focus-visible{outline:2px solid #fff;outline-offset:3px}
</style>
