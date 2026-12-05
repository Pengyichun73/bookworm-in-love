<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '../components/AppIcon.vue';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import ContentSkeleton from '../components/ContentSkeleton.vue';

const route = useRoute();
const router = useRouter();
const auth = useAuthStore();
const library = useLibraryStore();

const status = ref<'loading' | 'error'>('loading');
const message = ref('正在验证第三方扫码授权，请稍候…');

onMounted(async () => {
  const code = typeof route.query.code === 'string' ? route.query.code : '';
  const state = typeof route.query.state === 'string' ? route.query.state : '';
  const provider =
    (typeof route.params.provider === 'string' && route.params.provider)
    || (typeof route.query.provider === 'string' && route.query.provider)
    || sessionStorage.getItem('bookworm.oauth.provider')
    || '';

  if (!code || !state || !provider) {
    status.value = 'error';
    message.value = '缺少有效的授权回调参数（code / state / provider），请返回登录页重新发起扫码。';
    return;
  }

  try {
    const res = await auth.completeOAuth(provider, code, state);
    library.notify(res.newlyCreated ? '扫码登录成功，已自动创建网页账号。' : '扫码登录成功，欢迎回来。');
    await router.replace('/profile');
  } catch (failure) {
    status.value = 'error';
    message.value = failure instanceof Error ? failure.message : '第三方扫码授权验证失败，请重新尝试。';
  }
});
</script>

<template>
  <section class="callback-card" :aria-busy="status === 'loading'">
    <span class="callback-icon"><AppIcon name="ShieldCheck" :size="32" /></span>
    <h2>{{ status === 'loading' ? '正在完成扫码登录' : '扫码登录未能完成' }}</h2>
    <p :role="status === 'error' ? 'alert' : 'status'">{{ message }}</p>
    <ContentSkeleton v-if="status === 'loading'" variant="message" label="正在验证授权回调" />
    <RouterLink v-if="status === 'error'" class="primary-button" to="/login">
      返回登录页 <AppIcon name="ArrowRight" :size="16" />
    </RouterLink>
  </section>
</template>
<style scoped>
.callback-card{display:flex;flex-direction:column;align-items:center;gap:20px;max-width:600px;min-height:320px;margin:40px auto;padding:40px 32px;border:1px solid var(--border-subtle);border-radius:var(--radius-panel);background:var(--surface-elevated);text-align:center}.callback-icon{display:grid;place-items:center;width:64px;aspect-ratio:1;border-radius:50%;background:var(--input-bg);color:var(--muted)}.callback-card h2{font-size:26px;letter-spacing:-.03em}.callback-card p{color:var(--muted);font-size:13px;line-height:1.9;overflow-wrap:anywhere}.callback-card .content-skeleton{max-width:320px}.callback-card a:focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}@media(max-width:720px){.callback-card{margin:16px 0;padding:32px 20px}.callback-card h2{font-size:23px}}
</style>
