<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '../components/AppIcon.vue';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';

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
  <section class="empty-state account-empty">
    <AppIcon :name="status === 'loading' ? 'LoaderCircle' : 'ShieldCheck'" :size="42" />
    <h2>{{ status === 'loading' ? '正在完成扫码登录' : '扫码登录未能完成' }}</h2>
    <p>{{ message }}</p>
    <RouterLink v-if="status === 'error'" class="primary-button" to="/login">
      返回登录页 <AppIcon name="ArrowRight" :size="16" />
    </RouterLink>
  </section>
</template>
