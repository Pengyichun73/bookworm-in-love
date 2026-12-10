import { computed, onScopeDispose, reactive, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import { useAuthStore } from './auth';
import Service from '../utils/request';
import { isDemoMode } from '../config';
import { readLocal, saveLocal } from '../utils/storage';

export interface VisualPreferences { canvasEnabled: boolean; ambientColorEnabled: boolean; reducedMotion: boolean }
const defaults = (): VisualPreferences => ({ canvasEnabled: true, ambientColorEnabled: true, reducedMotion: false });
const guestKey = 'bookworm.visual-preferences.guest.v1';
function normalize(value: unknown): VisualPreferences {
  const result = defaults();
  if (value && typeof value === 'object') for (const key of Object.keys(result) as (keyof VisualPreferences)[]) {
    const candidate = (value as Record<string, unknown>)[key];
    if (typeof candidate === 'boolean') result[key] = candidate;
  }
  return result;
}

export const useVisualPreferencesStore = defineStore('visualPreferences', () => {
  const auth = useAuthStore();
  const api = new Service();
  const values = reactive(defaults());
  const loading = ref(false);
  const saving = ref(false);
  const loaded = ref(false);
  const dirty = ref(false);
  const error = ref('');
  const message = ref('');
  const query = matchMedia('(prefers-reduced-motion: reduce)');
  const systemReduced = ref(query.matches);
  const effectiveReducedMotion = computed(() => systemReduced.value || values.reducedMotion);
  const account = computed(() => auth.profile?.id && auth.token ? String(auth.profile.id) : '');
  const canEdit = computed(() => !loading.value && !saving.value && (account.value ? loaded.value : !auth.token && auth.ready));
  let revision = 0;
  let controller: AbortController | undefined;
  const changed = () => { systemReduced.value = query.matches; };
  query.addEventListener('change', changed);

  async function reload() {
    const generation = ++revision;
    controller?.abort();
    controller = new AbortController();
    loading.value = false; saving.value = false; loaded.value = false; dirty.value = false; error.value = ''; message.value = '';
    Object.assign(values, defaults());
    if (!account.value) {
      if (!auth.token) Object.assign(values, normalize(readLocal(guestKey, defaults())));
      return;
    }
    if (isDemoMode) { error.value = '账号偏好服务未连接，未读取或覆盖云端设置。'; return; }
    loading.value = true;
    try {
      const response = await api.get<VisualPreferences>({ url: '/api/user/userInfo/preferences', session: { token: auth.token }, signal: controller.signal });
      if (generation !== revision) return;
      if (!response.data || Object.keys(defaults()).some(key => typeof response.data[key as keyof VisualPreferences] !== 'boolean')) {
        throw new Error('账号偏好返回不完整，请重新读取，未覆盖云端设置。');
      }
      Object.assign(values, normalize(response.data)); loaded.value = true;
    } catch (failure) {
      if (generation === revision) error.value = failure instanceof Error ? failure.message : '读取视觉偏好失败，请重新读取。';
    } finally { if (generation === revision) loading.value = false; }
  }
  function toggle(key: keyof VisualPreferences) {
    if (!canEdit.value) return;
    values[key] = !values[key]; dirty.value = true; error.value = ''; message.value = '';
    if (!account.value) {
      if (saveLocal(guestKey, { ...values })) { dirty.value = false; message.value = '已保存到此浏览器的游客设置。'; }
      else error.value = '浏览器存储不可用，当前修改仅在本次页面中生效。';
    }
  }
  async function save() {
    if (!account.value || !canEdit.value || !dirty.value) return;
    const generation = revision;
    const snapshot = { ...values };
    saving.value = true; error.value = ''; message.value = '';
    try {
      await api.put<VisualPreferences>({ url: '/api/user/userInfo/preferences', data: snapshot, session: { token: auth.token }, signal: controller?.signal });
      if (generation === revision) { dirty.value = false; message.value = '已保存到当前账号。'; }
    } catch (failure) {
      if (generation === revision) error.value = `${failure instanceof Error ? failure.message : '保存未完成'} 当前预览尚未确认保存，可重新读取核对或再次保存相同设置。`;
    } finally { if (generation === revision) saving.value = false; }
  }
  watch([account, () => auth.sessionRevision, () => auth.ready], () => { void reload(); }, { immediate: true, flush: 'sync' });
  watch([() => values.ambientColorEnabled, () => values.canvasEnabled, effectiveReducedMotion], ([ambient, canvas, reduced]) => {
    const root = document.documentElement;
    root.dataset.ambientColor = String(ambient);
    root.dataset.canvasEnabled = String(canvas);
    root.dataset.reducedMotion = String(reduced);
  }, { immediate: true });
  onScopeDispose(() => { revision++; controller?.abort(); query.removeEventListener('change', changed); });
  return { values, loading, saving, loaded, dirty, error, message, account, canEdit, effectiveReducedMotion, reload, toggle, save };
});
