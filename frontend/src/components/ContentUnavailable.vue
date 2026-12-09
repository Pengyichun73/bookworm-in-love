<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';

defineProps<{ title?: string; message?: string; retryable?: boolean }>();
defineEmits<{ retry: [] }>();
const route = useRoute();
const router = useRouter();
const canReturn = computed(() => {
  const previous = router.options.history.state.back;
  if (typeof previous !== 'string' || !/^\/(?!\/)/.test(previous) || previous.includes('\\') || previous === route.fullPath) return false;
  return router.resolve(previous).name !== 'not-found';
});
</script>

<template>
  <section class="empty-state" aria-labelledby="unavailable-heading">
    <h1 id="unavailable-heading">{{ title || '找不到这个页面' }}</h1>
    <p role="status">{{ message || '请检查分享链接，或搜索声音、专辑和创作者。' }}</p>
    <nav class="recovery-actions" aria-label="继续浏览">
      <button v-if="retryable" class="secondary-button" @click="$emit('retry')">重新加载</button>
      <button v-if="canReturn" class="secondary-button" @click="router.back()">返回上一页</button>
      <RouterLink class="secondary-button" to="/search">搜索内容</RouterLink>
      <RouterLink class="text-link" to="/">返回发现页</RouterLink>
    </nav>
  </section>
</template>

<style scoped>
.recovery-actions { display:flex; flex-wrap:wrap; justify-content:center; align-items:center; gap:12px }
</style>
