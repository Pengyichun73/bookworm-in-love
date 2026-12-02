import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { user as userApi } from '../api';
import { isDemoMode } from '../config';
import type {
  OAuthProviderStatus,
  PasswordUpdatePayload,
  UpdateUserInfoInterface,
  UserInfoInterface,
  WebLoginPayload,
  WebRegisterPayload,
} from '../api/user/interfaces';

const DEFAULT_PROVIDERS: OAuthProviderStatus[] = [
  {
    provider: 'wechat',
    name: '微信扫码登录',
    configured: false,
    hint: '需连接后端并配置 WECHAT_WEB_APP_ID / WECHAT_WEB_APP_SECRET / WECHAT_WEB_REDIRECT_URI',
  },
  {
    provider: 'qq',
    name: 'QQ 扫码登录',
    configured: false,
    hint: '需连接后端并配置 QQ_WEB_APP_ID / QQ_WEB_APP_KEY / QQ_WEB_REDIRECT_URI',
  },
];

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem('token') || '');
  const profile = ref<UserInfoInterface | null>(null);
  const providers = ref<OAuthProviderStatus[]>([...DEFAULT_PROVIDERS]);
  const loading = ref(false);
  const ready = ref(false);

  const isAuthenticated = computed(() => Boolean(token.value && profile.value));

  function setSession(nextToken: string, nextUser?: UserInfoInterface | null) {
    token.value = nextToken;
    if (nextToken) {
      localStorage.setItem('token', nextToken);
    } else {
      localStorage.removeItem('token');
      localStorage.removeItem('refreshToken');
    }
    if (nextUser !== undefined) {
      profile.value = nextUser;
    }
  }

  function clearSession() {
    setSession('', null);
  }

  async function loadProviders() {
    if (isDemoMode) {
      providers.value = [...DEFAULT_PROVIDERS];
      return;
    }
    try {
      const res = await userApi.getOAuthProviders();
      if (Array.isArray(res.data) && res.data.length) {
        providers.value = res.data;
      }
    } catch {
      providers.value = [...DEFAULT_PROVIDERS];
    }
  }

  async function initialize() {
    if (isDemoMode) {
      ready.value = true;
      return;
    }
    await loadProviders();
    if (token.value) {
      try {
        const res = await userApi.getUserInfo();
        profile.value = res.data;
      } catch {
        clearSession();
      }
    }
    ready.value = true;
  }

  async function login(payload: WebLoginPayload) {
    loading.value = true;
    try {
      const res = await userApi.login(payload);
      setSession(res.data.token, res.data.user || null);
      if (!profile.value) {
        profile.value = (await userApi.getUserInfo()).data;
      }
      return res.data;
    } finally {
      loading.value = false;
    }
  }

  async function register(payload: WebRegisterPayload) {
    loading.value = true;
    try {
      const res = await userApi.register(payload);
      setSession(res.data.token, res.data.user || null);
      if (!profile.value) {
        profile.value = (await userApi.getUserInfo()).data;
      }
      return res.data;
    } finally {
      loading.value = false;
    }
  }

  async function logout() {
    try {
      if (!isDemoMode && token.value) {
        await userApi.logout();
      }
    } catch {
      // 清理本地态即可
    } finally {
      clearSession();
    }
  }

  async function updateProfile(payload: UpdateUserInfoInterface) {
    loading.value = true;
    try {
      const res = await userApi.updateUserInfo(payload);
      profile.value = res.data;
      return res.data;
    } finally {
      loading.value = false;
    }
  }

  async function changePassword(payload: PasswordUpdatePayload) {
    loading.value = true;
    try {
      const res = await userApi.changePassword(payload);
      if (res.data.token) {
        setSession(res.data.token, res.data.user || profile.value);
      }
      return res.data;
    } finally {
      loading.value = false;
    }
  }

  async function startOAuth(provider: string) {
    const res = await userApi.getOAuthAuthorizeUrl(provider);
    sessionStorage.setItem('bookworm.oauth.provider', provider);
    window.location.href = res.data.authorizeUrl;
  }

  async function completeOAuth(provider: string, code: string, state: string) {
    loading.value = true;
    try {
      const res = await userApi.completeOAuthCallback(provider, code, state);
      setSession(res.data.token, res.data.user || null);
      sessionStorage.removeItem('bookworm.oauth.provider');
      return res.data;
    } finally {
      loading.value = false;
    }
  }

  return {
    token,
    profile,
    providers,
    loading,
    ready,
    isAuthenticated,
    initialize,
    loadProviders,
    login,
    register,
    logout,
    updateProfile,
    changePassword,
    startOAuth,
    completeOAuth,
    clearSession,
  };
});
