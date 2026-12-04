<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';

interface TurnstileApi {
  render(container: HTMLElement, options: Record<string, unknown>): string;
  reset(id: string): void;
  remove(id: string): void;
}
const props = defineProps<{ action: 'login' | 'signup' }>();
const emit = defineEmits<{ token: [value: string] }>();
const container = ref<HTMLElement>();
const error = ref('');
let widgetId: string | undefined;
let disposed = false;
const api = () => (window as Window & { turnstile?: TurnstileApi }).turnstile;
function reset() {
  emit('token', '');
  if (widgetId) api()?.reset(widgetId);
}
defineExpose({ reset });
onMounted(async () => {
  try {
    if (!api()) {
      await new Promise<void>((resolve, reject) => {
        const existing = document.querySelector<HTMLScriptElement>('script[data-bookworm-turnstile]');
        const script = existing || document.createElement('script');
        const timer = window.setTimeout(() => {
          script.remove();
          reject(new Error('验证组件加载超时，请刷新页面重试。'));
        }, 15000);
        script.addEventListener('load', () => { window.clearTimeout(timer); resolve(); }, { once: true });
        script.addEventListener('error', () => {
          window.clearTimeout(timer);
          script.remove();
          reject(new Error('验证组件加载失败，请刷新页面重试。'));
        }, { once: true });
        if (!existing) {
          script.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
          script.async = true;
          script.defer = true;
          script.dataset.bookwormTurnstile = 'true';
          document.head.appendChild(script);
        }
      });
    }
    if (disposed || !container.value) return;
    widgetId = api()!.render(container.value, {
      sitekey: import.meta.env.VITE_TURNSTILE_SITE_KEY || '0x4AAAAAAGfSH2_vb5wVMCSw',
      action: props.action,
      theme: 'auto',
      size: 'flexible',
      callback: (token: string) => { error.value = ''; emit('token', token); },
      'expired-callback': () => emit('token', ''),
      'error-callback': () => { emit('token', ''); error.value = '人机验证暂不可用，请稍后重试。'; },
    });
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '验证组件加载失败。';
  }
});
onBeforeUnmount(() => {
  disposed = true;
  if (widgetId) api()?.remove(widgetId);
  emit('token', '');
});
</script>

<template>
  <div class="turnstile-challenge">
    <div ref="container" />
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>
