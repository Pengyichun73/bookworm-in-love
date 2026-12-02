<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '../components/AppIcon.vue';
import { isDemoMode } from '../config';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import type { OAuthProviderStatus } from '../api/user/interfaces';

const route = useRoute();
const router = useRouter();
const auth = useAuthStore();
const library = useLibraryStore();

const mode = ref<'login' | 'register'>(route.path === '/register' ? 'register' : 'login');
const account = ref('');
const password = ref('');
const confirmPassword = ref('');
const nickname = ref('');
const showPassword = ref(false);
const errorMessage = ref('');
const oauthPending = ref('');

const redirectTarget = computed(() => {
  const raw = typeof route.query.redirect === 'string' ? route.query.redirect : '';
  return raw.startsWith('/') && !raw.startsWith('//') ? raw : '/profile';
});

watch(() => route.path, (path) => {
  mode.value = path === '/register' ? 'register' : 'login';
  errorMessage.value = '';
});

function switchMode(next: 'login' | 'register') {
  mode.value = next;
  errorMessage.value = '';
  if (route.path !== (next === 'register' ? '/register' : '/login')) {
    void router.replace({ path: next === 'register' ? '/register' : '/login', query: route.query });
  }
}

async function submitForm() {
  errorMessage.value = '';
  if (isDemoMode) {
    errorMessage.value = '当前未配置后端接口地址（VITE_API_BASE_URL），离线体验模式下无法注册或登录。';
    return;
  }
  const trimmedAccount = account.value.trim();
  if (!trimmedAccount) {
    errorMessage.value = '请输入用户名或 11 位手机号。';
    return;
  }
  if (password.value.length < 8) {
    errorMessage.value = '密码长度需在 8 到 64 位之间，且同时包含字母和数字。';
    return;
  }
  if (mode.value === 'register' && password.value !== confirmPassword.value) {
    errorMessage.value = '两次输入的密码不一致。';
    return;
  }

  try {
    if (mode.value === 'login') {
      await auth.login({ account: trimmedAccount, password: password.value });
      library.notify('登录成功，欢迎回来。');
    } else {
      await auth.register({
        account: trimmedAccount,
        password: password.value,
        confirmPassword: confirmPassword.value,
        nickname: nickname.value.trim() || undefined,
      });
      library.notify('账号已创建并登录。');
    }
    await router.push(redirectTarget.value);
  } catch (failure) {
    errorMessage.value = failure instanceof Error ? failure.message : '请求未完成，请稍后重试。';
  }
}

async function handleOAuthClick(item: OAuthProviderStatus) {
  errorMessage.value = '';
  if (isDemoMode) {
    errorMessage.value = '离线体验模式未连接后端，暂无法发起第三方扫码授权。';
    return;
  }
  if (!item.configured) {
    errorMessage.value = `${item.name}尚未配置开放平台密钥：${item.hint}`;
    return;
  }
  oauthPending.value = item.provider;
  try {
    await auth.startOAuth(item.provider);
  } catch (failure) {
    oauthPending.value = '';
    errorMessage.value = failure instanceof Error ? failure.message : '无法生成第三方扫码授权链接。';
  }
}

onMounted(() => {
  void auth.loadProviders();
});
</script>

<template>
  <section class="auth-page">
    <div class="auth-topbar">
      <RouterLink class="auth-back-link" to="/">
        <AppIcon name="ArrowLeft" :size="16" />
        <span>返回发现页</span>
      </RouterLink>
      <span class="auth-service-pill">
        <i :class="{ offline: isDemoMode }"></i>
        {{ isDemoMode ? '离线演示 · 未连接后端' : '网页账号服务' }}
      </span>
    </div>

    <div class="auth-split">
      <div class="auth-editorial">
        <span class="eyebrow">YOUR OWN LISTENING ROOM</span>
        <h1>把喜欢的声音，<br />留在你的书架。</h1>
        <p class="auth-subtitle">网页端统一账号体系，摆脱小程序依赖，同步你的收藏书架、播放进度、直播互动与客服记录。</p>
        <div class="auth-features">
          <article class="auth-feature-row">
            <span class="auth-feature-icon"><AppIcon name="Library" :size="18" /></span>
            <div>
              <strong>跨端进度续播</strong>
              <p>登录后同步订阅专辑、单集收藏与播放断点。</p>
            </div>
          </article>
          <article class="auth-feature-row">
            <span class="auth-feature-icon"><AppIcon name="Radio" :size="18" /></span>
            <div>
              <strong>直播间互动与连麦</strong>
              <p>支持关注主播、直播间公聊与连麦申请审批。</p>
            </div>
          </article>
          <article class="auth-feature-row">
            <span class="auth-feature-icon"><AppIcon name="QrCode" :size="18" /></span>
            <div>
              <strong>开放平台网页扫码</strong>
              <p>预留微信开放平台与 QQ 互联标准 OAuth2 接入。</p>
            </div>
          </article>
        </div>
      </div>

      <section class="auth-card" aria-labelledby="auth-heading">
        <div class="auth-tabs" role="tablist" aria-label="登录或注册">
          <button
            type="button"
            role="tab"
            :aria-selected="mode === 'login'"
            :class="{ active: mode === 'login' }"
            @click="switchMode('login')"
          >账号登录</button>
          <button
            type="button"
            role="tab"
            :aria-selected="mode === 'register'"
            :class="{ active: mode === 'register' }"
            @click="switchMode('register')"
          >新用户注册</button>
        </div>

        <h2 id="auth-heading" class="sr-only">{{ mode === 'login' ? '账号登录' : '新用户注册' }}</h2>

        <p v-if="isDemoMode" class="soft-note auth-demo-note">
          当前未配置 <code>VITE_API_BASE_URL</code>，处于离线演示模式。部署或本地启动后端后即可使用注册与登录。
        </p>

        <form class="auth-form" @submit.prevent="submitForm">
          <label class="auth-field">
            <span>用户名或手机号</span>
            <input
              v-model="account"
              type="text"
              autocomplete="username"
              maxlength="32"
              placeholder="输入 3-32 位字母开头用户名或 11 位手机号"
              :disabled="auth.loading"
            />
          </label>

          <label class="auth-field">
            <span>密码</span>
            <div class="auth-password-wrap">
              <input
                v-model="password"
                :type="showPassword ? 'text' : 'password'"
                :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
                maxlength="64"
                placeholder="输入 8 位以上包含字母与数字的密码"
                :disabled="auth.loading"
              />
              <button
                type="button"
                class="auth-eye-btn"
                :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                @click="showPassword = !showPassword"
              >
                <AppIcon :name="showPassword ? 'EyeOff' : 'Eye'" :size="17" />
              </button>
            </div>
          </label>

          <template v-if="mode === 'register'">
            <label class="auth-field">
              <span>确认密码</span>
              <input
                v-model="confirmPassword"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="new-password"
                maxlength="64"
                placeholder="再次输入密码"
                :disabled="auth.loading"
              />
            </label>

            <label class="auth-field">
              <span>昵称（可选）</span>
              <input
                v-model="nickname"
                type="text"
                maxlength="32"
                placeholder="留空将自动使用账号生成默认昵称"
                :disabled="auth.loading"
              />
            </label>
          </template>

          <p v-if="errorMessage" class="error-panel auth-error">{{ errorMessage }}</p>

          <button class="primary-button auth-submit" type="submit" :disabled="auth.loading || isDemoMode">
            <span>{{ auth.loading ? '正在提交…' : (mode === 'login' ? '登录恋上听书' : '创建账号并登录') }}</span>
            <AppIcon name="ArrowRight" :size="17" />
          </button>
        </form>

        <div class="auth-divider">
          <span>第三方网页扫码登录</span>
        </div>

        <div class="oauth-grid">
          <button
            v-for="item in auth.providers"
            :key="item.provider"
            type="button"
            class="oauth-card"
            :class="{ unconfigured: !item.configured || isDemoMode }"
            :disabled="Boolean(oauthPending)"
            :title="item.hint"
            @click="handleOAuthClick(item)"
          >
            <span class="oauth-name">
              <AppIcon name="QrCode" :size="16" />
              {{ item.name }}
            </span>
            <span class="oauth-badge" :class="item.configured && !isDemoMode ? 'ready' : 'pending'">
              {{ oauthPending === item.provider ? '跳转中…' : (isDemoMode ? '离线模式' : (item.configured ? '官方扫码' : '未配置密钥')) }}
            </span>
          </button>
        </div>

        <p class="auth-oauth-note">
          配置 <code>WECHAT_WEB_APP_ID</code> / <code>QQ_WEB_APP_ID</code> 等开放平台环境变量后即可跳转官方扫码授权，未配置时不展示虚假二维码。
        </p>
      </section>
    </div>
  </section>
</template>
