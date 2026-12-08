<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { creatorsApi, type PublicCreator } from '../api/creators';
import AppIcon from './AppIcon.vue';
import SearchSuggestionArtwork from './SearchSuggestionArtwork.vue';

const props = defineProps<{ creatorId: number }>();
const emit = defineEmits<{ profile: [value: PublicCreator | null] }>();
const profile = ref<PublicCreator | null>(null);
const unavailable = ref(false);
let controller: AbortController | undefined;
let version = 0;
async function load() {
  const request = ++version;
  controller?.abort();
  controller = new AbortController();
  profile.value = null;
  emit('profile', null);
  unavailable.value = false;
  if (!Number.isSafeInteger(props.creatorId) || props.creatorId < 1) return;
  try {
    const response = await creatorsApi.profile(props.creatorId, controller.signal);
    if (request === version && response.data.id === props.creatorId) { profile.value = response.data; emit('profile', profile.value); }
  } catch { if (request === version) unavailable.value = true; }
}
watch(() => props.creatorId, load, { immediate: true });
onBeforeUnmount(() => { version++; controller?.abort(); });
</script>

<template>
  <section class="now-playing-creator" aria-label="创作者资料">
    <header><h3>关于创作者</h3><AppIcon name="User" :size="15" /></header>
    <RouterLink v-if="profile" class="creator-summary" :to="`/creator/${profile.id}`"><SearchSuggestionArtwork :cover="profile.avatarUrl" creator /><div><strong>{{ profile.nickname }}</strong><small>查看创作者主页<AppIcon name="ArrowUpRight" :size="11" /></small></div></RouterLink>
    <p v-if="profile?.intro">{{ profile.intro }}</p>
    <p v-else-if="unavailable">创作者资料暂时没有抵达。<button type="button" @click="load">再试一次</button></p>
    <p v-else-if="!profile" role="status">正在读取公开资料…</p>
  </section>
</template>

<style scoped>
.now-playing-creator{padding:18px;border-radius:10px;background:var(--surface);margin-bottom:16px}.now-playing-creator header{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:16px}.now-playing-creator h3{font-size:13px}.now-playing-creator header svg{color:var(--muted)}.creator-summary{display:flex;align-items:center;gap:12px}.creator-summary strong{font-size:14px;line-height:1.5;overflow-wrap:anywhere}.creator-summary small{display:flex;align-items:center;gap:4px;font-size:10px;color:var(--muted);margin-top:5px}.now-playing-creator p{margin-top:14px;color:var(--muted);font-size:11px;line-height:1.8;display:-webkit-box;-webkit-line-clamp:4;-webkit-box-orient:vertical;overflow:hidden;overflow-wrap:anywhere}.now-playing-creator p button{color:var(--text);text-decoration:underline;margin-left:6px}.now-playing-creator :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
