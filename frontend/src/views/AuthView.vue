<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '../components/AppIcon.vue';
import TurnstileChallenge from '../components/TurnstileChallenge.vue';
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
const turnstileToken = ref('');
const challenge = ref<InstanceType<typeof TurnstileChallenge>>();
const passwordLengthValid = computed(() => password.value.length >= 8 && password.value.length <= 64);
const passwordCharactersValid = computed(() => /[a-zA-Z]/.test(password.value) && /[0-9]/.test(password.value));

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
  if (auth.loading) return;
  errorMessage.value = '';
  if (isDemoMode) {
    errorMessage.value = '当前页面为离线展示，请在本地开发环境使用注册或登录。';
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

  if (!turnstileToken.value) {
    errorMessage.value = '请先完成人机验证。';
    return;
  }
  const submittedToken = turnstileToken.value;
  turnstileToken.value = '';
  try {
    if (mode.value === 'login') {
      await auth.login({ account: trimmedAccount, password: password.value, turnstileToken: submittedToken });
      library.notify('登录成功，欢迎回来。');
    } else {
      await auth.register({
        account: trimmedAccount,
        password: password.value,
        confirmPassword: confirmPassword.value,
        nickname: nickname.value.trim() || undefined,
        turnstileToken: submittedToken,
      });
      library.notify('账号已创建并登录。');
    }
    await router.push(redirectTarget.value);
  } catch (failure) {
    errorMessage.value = failure instanceof Error ? failure.message : '请求未完成，请稍后重试。';
  } finally {
    turnstileToken.value = '';
    challenge.value?.reset();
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
        {{ isDemoMode ? '离线演示 · 未连接后端' : '网页账号服务 · 安全连接' }}
      </span>
    </div>

    <div class="auth-split">
      <div class="auth-editorial">
        <span class="eyebrow">YOUR OWN LISTENING ROOM</span>
        <h1>把喜欢的声音，<br />留在你的书架。</h1>
        <p class="auth-subtitle">使用网页账号管理你的声音空间、云端收听进度、购买与客服记录。书架收录保存在当前浏览器。</p>
        <div class="auth-features">
          <article class="auth-feature-row">
            <span class="auth-feature-icon"><AppIcon name="Library" :size="18" /></span>
            <div>
              <strong>统一书架与进度续播</strong>
              <p>浏览器书架整理喜好，登录后同步云端播放断点。</p>
            </div>
          </article>
          <article class="auth-feature-row">
              <span class="auth-feature-icon"><AppIcon name="Headphones" :size="18" /></span>
            <div>
                <strong>余额购买与会员收听</strong>
                <p>专辑、单集与会员购买记录均保存在你的账号中。</p>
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
        <div class="auth-tabs" :class="{ 'is-register': mode === 'register' }" role="group" aria-label="登录或注册">
          <span class="auth-tab-pill" aria-hidden="true"></span>
          <button
            type="button"
            :aria-pressed="mode === 'login'"
            :class="{ active: mode === 'login' }"
            @click="switchMode('login')"
          >账号登录</button>
          <button
            type="button"
            :aria-pressed="mode === 'register'"
            :class="{ active: mode === 'register' }"
            @click="switchMode('register')"
          >新用户注册</button>
        </div>

        <h2 id="auth-heading" class="sr-only">{{ mode === 'login' ? '账号登录' : '新用户注册' }}</h2>

        <p v-if="isDemoMode" class="soft-note auth-demo-note">
          当前页面为离线展示。注册、登录和账号管理请在本地开发环境使用。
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

          <div class="auth-password-rules" aria-label="密码规则核对"><span :class="{ valid: passwordLengthValid }"><AppIcon name="Check" :size="13" />8–64 位长度</span><span :class="{ valid: passwordCharactersValid }"><AppIcon name="Check" :size="13" />含字母与数字</span><span v-if="mode === 'register'" :class="{ valid: Boolean(password && password === confirmPassword) }"><AppIcon name="Check" :size="13" />两次密码一致</span></div>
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

          <div v-if="!isDemoMode" class="auth-challenge"><TurnstileChallenge :key="mode" ref="challenge" :action="mode === 'register' ? 'signup' : 'login'" @token="turnstileToken = $event" /></div>
          <p v-if="errorMessage" class="error-panel auth-error" role="alert">{{ errorMessage }}</p>

          <button class="primary-button auth-submit" type="submit" :disabled="auth.loading || isDemoMode || !turnstileToken">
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

<style scoped>
.auth-page{max-width:1020px;min-width:0;margin:auto;display:grid;gap:24px;line-height:var(--body-leading,1.65)}.auth-topbar{display:flex;align-items:center;justify-content:space-between;gap:14px;flex-wrap:wrap}.auth-back-link{display:inline-flex;align-items:center;gap:7px;font-size:12px;color:var(--muted)}.auth-service-pill{display:inline-flex;align-items:center;gap:7px;padding:6px 10px;border:1px solid var(--border-subtle);border-radius:999px;font-size:12px;color:var(--muted);background:var(--surface-elevated)}.auth-service-pill i{width:5px;height:5px;border-radius:50%;background:var(--primary)}.auth-service-pill i.offline{background:var(--subdued)}
.auth-split{display:grid;grid-template-columns:minmax(0,430px);justify-content:center;gap:24px;align-items:start}.auth-editorial{display:flex;flex-direction:column;justify-content:flex-start;gap:28px;min-width:0;padding:28px;border:1px solid var(--border-subtle);border-radius:var(--radius-panel);background:radial-gradient(ellipse at 0 0,rgba(30,215,96,.14),transparent 70%),#121212}.auth-editorial h1{font-size:calc(clamp(30px,4.4cqi,50px) * var(--font-scale,1));line-height:1.22;letter-spacing:var(--heading-tracking,-.045em);margin:0}.auth-subtitle{font-size:calc(14px * var(--font-scale,1));color:var(--muted);max-width:420px;margin:0}.auth-features{display:grid;gap:22px;margin:0}.auth-feature-row{display:flex;align-items:flex-start;gap:12px;animation:auth-feature-enter 280ms var(--ease-spotify) both}.auth-feature-row:nth-child(2){animation-delay:45ms}.auth-feature-row:nth-child(3){animation-delay:90ms}.auth-feature-icon{display:grid;place-items:center;width:34px;height:34px;flex-shrink:0;border-radius:var(--radius-md);background:var(--surface-elevated);color:var(--muted)}.auth-feature-row strong{font-size:calc(14px * var(--font-scale,1))}.auth-feature-row p{font-size:12px;color:var(--muted);margin-top:6px}
.auth-card{min-width:0;padding:24px;border:1px solid var(--border-default);border-radius:var(--radius-panel);background:#181818;box-shadow:none}.auth-tabs{position:relative;isolation:isolate;display:flex;padding:4px;margin-bottom:24px;border:0;border-radius:999px;background:#121212}.auth-tab-pill{position:absolute;inset:4px auto 4px 4px;width:calc((100% - 8px)/2);background:var(--selected-bg);border-radius:999px;transition:transform 220ms var(--ease-spotify);z-index:-1}.is-register .auth-tab-pill{transform:translateX(100%)}.auth-tabs button{flex:1;min-width:0;padding:10px 4px;border:0;border-radius:999px;font-size:12px;font-weight:600;background:transparent;color:var(--muted)}.auth-tabs button.active{color:var(--selected-text)}.auth-form{display:grid;gap:18px}.auth-field{display:grid;gap:9px;font-size:12px;color:var(--muted)}.auth-field input{width:100%;min-width:0;height:46px;padding:10px 14px;border:1px solid var(--border-default);border-radius:var(--radius-control);background:#121212;color:var(--text);font-size:calc(14px * var(--font-scale,1))}.auth-field input:focus{box-shadow:inset 0 0 0 1px #fff}.auth-password-wrap{position:relative;display:flex;align-items:center}.auth-password-wrap input{padding-right:48px}.auth-eye-btn{position:absolute;right:8px;display:grid;place-items:center;width:34px;height:34px;background:transparent;color:var(--muted);border-radius:var(--radius-control)}.auth-eye-btn:hover{color:var(--text)}.auth-password-rules{display:flex;gap:7px 12px;flex-wrap:wrap;font-size:12px;color:var(--muted)}.auth-password-rules span{display:flex;align-items:center;gap:4px}.auth-password-rules .valid{color:var(--primary)}.auth-submit{display:flex;justify-content:space-between;align-items:center;width:100%;min-height:46px;border-radius:999px;gap:12px;background:#1ed760;color:#000}.auth-submit:active:not(:disabled){transform:scale(.96)}.auth-challenge{min-height:102px;min-width:0;max-width:100%;padding:6px;border:1px solid var(--border-subtle);border-radius:8px;background:#121212;overflow-wrap:anywhere}.auth-challenge :deep(.cf-turnstile),.auth-challenge :deep(iframe){max-width:100%}.auth-error{margin:0;overflow-wrap:anywhere}.auth-demo-note{margin-bottom:20px}
.auth-divider{display:flex;align-items:center;gap:12px;margin:24px 0 16px;font-size:12px;color:var(--muted)}.auth-divider:before,.auth-divider:after{content:'';height:1px;flex:1;background:var(--border-subtle)}.oauth-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}.oauth-card{display:flex;flex-direction:column;align-items:center;gap:6px;min-width:0;padding:12px 6px;border:1px solid var(--border-default);border-radius:24px;background:#121212;color:var(--text)}.oauth-card:hover{background:var(--surface-hover)}.oauth-card.unconfigured{opacity:.75}.oauth-name{display:inline-flex;align-items:center;gap:6px;font-size:12px}.oauth-badge{font-size:12px;color:var(--muted)}.oauth-badge.ready{color:var(--primary)}.auth-oauth-note{margin-top:18px;font-size:12px;color:var(--muted);overflow-wrap:anywhere}.auth-oauth-note code{font-size:inherit}.auth-page :is(a,button,input):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}@container main-canvas (min-width:800px){.auth-split{grid-template-columns:minmax(0,1.05fr) minmax(320px,430px)}}@media(max-width:480px){.auth-card,.auth-editorial{padding:20px 16px}.auth-field input{font-size:16px}}@keyframes auth-feature-enter{from{opacity:0;transform:translateY(5px)}to{opacity:1;transform:none}}@media(prefers-reduced-motion:reduce){.auth-feature-row{animation:none}.auth-tab-pill,.auth-submit,.oauth-card{transition:none}.auth-submit:active:not(:disabled){transform:none}}
.auth-submit{scroll-margin-bottom:calc(var(--player) + 100px)}
.auth-card{display:block}
</style>
