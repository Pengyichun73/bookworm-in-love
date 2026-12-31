import { computed, onScopeDispose, ref } from 'vue';
import { RequestError } from '../utils/errors';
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
  LoginResponseInterface,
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
  const restoreError = ref('');
  const restoring = ref(false);
  let sessionVersion = 0;
  const sessionRevision = ref(0);
  let accountRequestVersion = 0;
  let initialization: Promise<void> | undefined;
  let initializationVersion = -1;
  let initializationOperation = -1;
  let providerRequest: Promise<void> | undefined;
  let providersLoadedAt = 0;

  const isAuthenticated = computed(() => Boolean(token.value && profile.value));

  function setSession(nextToken: string, nextUser?: UserInfoInterface | null) {
    restoreError.value = '';
    ready.value = false;
    sessionVersion++;
    if (nextToken) {
      localStorage.setItem('token', nextToken);
    } else {
      localStorage.removeItem('token');
      localStorage.removeItem('refreshToken');
    }
    if (nextUser !== undefined) {
      profile.value = nextUser;
    }
    token.value = nextToken;
    sessionRevision.value = sessionVersion;
  }

  function clearSession() {
    accountRequestVersion++;
    loading.value = false;
    setSession('', null);
    ready.value = true;
  }

  function loadProviders(): Promise<void> {
    if (providerRequest) return providerRequest;
    if (Date.now() - providersLoadedAt < 60000) return Promise.resolve();
    providerRequest = fetchProviders().finally(() => { providerRequest = undefined; });
    return providerRequest;
  }

  async function fetchProviders() {
    if (isDemoMode) {
      providers.value = [...DEFAULT_PROVIDERS];
      return;
    }
    try {
      const res = await userApi.getOAuthProviders();
      if (Array.isArray(res.data) && res.data.length) {
        providers.value = res.data;
        providersLoadedAt = Date.now();
      }
    } catch {
      providers.value = [...DEFAULT_PROVIDERS];
    }
  }

  function initialize(): Promise<void> {
    void loadProviders();
    if (initialization && initializationVersion === sessionVersion && initializationOperation === accountRequestVersion) return initialization;
    const version = sessionVersion;
    initializationVersion = version;
    initializationOperation = accountRequestVersion;
    restoring.value = true;
    const request = restoreIdentity(version, accountRequestVersion).finally(() => {
      if (initialization === request) { initialization = undefined; restoring.value = false; }
    });
    initialization = request;
    return request;
  }

  async function restoreIdentity(version: number, operation: number) {
    if (isDemoMode) {
      ready.value = true;
      return;
    }
    if (token.value) {
      try {
        const res = await userApi.getUserInfo();
        if (version !== sessionVersion || operation !== accountRequestVersion) return;
        if (!Number.isSafeInteger(res.data?.id) || res.data.id <= 0) throw new Error();
        profile.value = res.data;
        restoreError.value = '';
      } catch (failure) {
        if (version !== sessionVersion || operation !== accountRequestVersion) return;
        if (failure instanceof RequestError && (failure.code === 401 || failure.code === 208)) clearSession();
        else restoreError.value = profile.value ? '账号资料暂未更新' : '暂时无法确认登录身份，个人数据已暂停加载';
        return;
      }
    }
    if (operation === accountRequestVersion && (version === sessionVersion || !token.value)) ready.value = true;
  }

  function syncSession(event: StorageEvent) {
    if (event.storageArea !== localStorage || (event.key !== 'token' && event.key !== null)) return;
    const current = localStorage.getItem('token') || '';
    if (token.value === current) return;
    accountRequestVersion++;
    loading.value = ready.value = false;
    restoreError.value = '';
    profile.value = null;
    token.value = current;
    sessionRevision.value = ++sessionVersion;
    if (current) void initialize();
    else ready.value = true;
  }
  window.addEventListener('storage', syncSession);
  onScopeDispose(() => window.removeEventListener('storage', syncSession));

  async function authenticate(request: () => Promise<{ data: LoginResponseInterface }>) {
    const operation = ++accountRequestVersion;
    loading.value = true;
    try {
      const res = await request();
      if (operation !== accountRequestVersion) throw new Error('账号状态已变化，请重新登录。');
      setSession(res.data.token, res.data.user || null);
      const version = sessionVersion;
      if (!profile.value) {
        await initialize();
        if (operation !== accountRequestVersion || version !== sessionVersion) throw new Error('账号状态已变化，请重新登录。');
        if (!profile.value) throw new Error(restoreError.value || '登录身份暂时无法确认，请重试。');
      }
      ready.value = true;
      return res.data;
    } finally {
      if (operation === accountRequestVersion) loading.value = false;
    }
  }

  function login(payload: WebLoginPayload) { return authenticate(() => userApi.login(payload)); }

  function register(payload: WebRegisterPayload) { return authenticate(() => userApi.register(payload)); }

  async function logout() {
    const request = !isDemoMode && token.value ? userApi.logout() : Promise.resolve();
    clearSession();
    try {
      await request;
    } catch {
      // 清理本地态即可
    }
  }

  async function updateProfile(payload: UpdateUserInfoInterface) {
    const version = sessionVersion;
    const operation = accountRequestVersion;
    loading.value = true;
    try {
      const res = await userApi.updateUserInfo(payload);
      if (version !== sessionVersion || operation !== accountRequestVersion) throw new Error('账号状态已变化，请重新打开个人资料。');
      profile.value = res.data;
      return res.data;
    } finally {
      if (version === sessionVersion && operation === accountRequestVersion) loading.value = false;
    }
  }

  async function changePassword(payload: PasswordUpdatePayload) {
    const operation = ++accountRequestVersion;
    const version = sessionVersion;
    loading.value = true;
    try {
      const res = await userApi.changePassword(payload);
      if (operation !== accountRequestVersion || version !== sessionVersion) throw new Error('账号状态已变化，请重新登录。');
      if (res.data.token) {
        setSession(res.data.token, res.data.user || profile.value);
        ready.value = true;
      }
      return res.data;
    } finally {
      if (operation === accountRequestVersion) loading.value = false;
    }
  }

  async function startOAuth(provider: string) {
    const operation = ++accountRequestVersion;
    const version = sessionVersion;
    const res = await userApi.getOAuthAuthorizeUrl(provider);
    if (operation !== accountRequestVersion || version !== sessionVersion) throw new Error('账号状态已变化，请重新发起扫码登录。');
    sessionStorage.setItem('bookworm.oauth.provider', provider);
    window.location.href = res.data.authorizeUrl;
  }

  async function completeOAuth(provider: string, code: string, state: string) {
    const result = await authenticate(() => userApi.completeOAuthCallback(provider, code, state));
    sessionStorage.removeItem('bookworm.oauth.provider');
    return result;
  }

  return {
    token,
    sessionRevision,
    profile,
    providers,
    loading,
    ready,
    restoreError,
    restoring,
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
