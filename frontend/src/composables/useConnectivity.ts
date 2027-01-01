import { onScopeDispose, readonly, ref, watch } from 'vue';

const online = ref(navigator.onLine);
const restored = ref(false);
const restoration = ref(0);

// 由应用外壳统一监听。后台标签页回到前台才恢复当前页面仍需要的读取。
export function useConnectivity() {
  let pending = false;
  let timer: number | undefined;
  function update() {
    if (!navigator.onLine) {
      online.value = restored.value = pending = false;
      clearTimeout(timer);
      return;
    }
    if (!online.value) pending = true;
    online.value = true;
    if (!pending || document.hidden) return;
    pending = false;
    restored.value = true;
    clearTimeout(timer);
    timer = window.setTimeout(() => { restored.value = false; }, 2600);
    restoration.value++;
  }
  window.addEventListener('online', update);
  window.addEventListener('offline', update);
  window.addEventListener('pageshow', update);
  document.addEventListener('visibilitychange', update);
  update();
  onScopeDispose(() => {
    clearTimeout(timer);
    window.removeEventListener('online', update);
    window.removeEventListener('offline', update);
    window.removeEventListener('pageshow', update);
    document.removeEventListener('visibilitychange', update);
  });
  return { online: readonly(online), restored: readonly(restored) };
}

// 只在使用方显式登记读取操作，避免重放付款、上传和生成等写请求。
export function onReconnect(read: () => void) {
  watch(restoration, () => { if (online.value) read(); }, { flush: 'post' });
}
