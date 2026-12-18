<script setup lang="ts">
import { usePictureInPictureStore } from '../stores/pictureInPicture';
import AppIcon from './AppIcon.vue';
const preference = usePictureInPictureStore();
</script>

<template>
  <section class="settings-panel pip-preferences" aria-labelledby="pip-preferences-heading">
    <header><span class="pip-preferences-mark"><AppIcon name="Maximize2" :size="21" /></span><div><h2 id="pip-preferences-heading">让声音，留在桌面</h2><p>切换工作，也不必离开正在听的这一首。</p></div></header>
    <div class="setting-row"><div><strong>切换标签页时自动画中画</strong><p>{{ preference.supported ? '仅在正在播放且离开当前标签页时请求开启，返回后自动关闭；启用设置不会立即弹窗，仍需浏览器允许自动进入。' : '此浏览器暂不支持独立桌面画中画，仍可使用页内迷你播放器。' }}</p></div><button class="pip-toggle" role="switch" :aria-checked="preference.autoEnter" :disabled="!preference.supported" aria-label="切换标签页时自动画中画" @click="preference.autoEnter = !preference.autoEnter; preference.offerDismissed = true"><span /></button></div>
    <div class="setting-row"><div><strong>展示专辑封面</strong><p>关闭后使用紧凑布局，播放与进度控制保持不变。</p></div><button class="pip-toggle" role="switch" :aria-checked="preference.artwork" aria-label="在画中画中展示专辑封面" @click="preference.artwork = !preference.artwork"><span /></button></div>
    <p v-if="preference.autoEnter && preference.autoHandlerAvailable === false" class="pip-setting-notice" role="status">当前浏览器不支持自动进入操作，请使用播放器上的画中画按钮手动开启。</p>
    <p v-if="preference.storageError" class="pip-setting-notice" role="status">{{ preference.storageError }}</p>
    <footer><AppIcon name="ShieldCheck" :size="15" /><span>仅此浏览器保存。独立窗口可悬浮于其他应用之上，但依赖原标签页，关闭原页会关闭小窗。</span></footer>
  </section>
</template>

<style scoped>
.pip-preferences header>div{min-width:0}.pip-preferences header h2{line-height:1.35;letter-spacing:-.03em}.pip-preferences .setting-row{align-items:flex-start}.pip-preferences .setting-row>div{flex:1;min-width:0}.pip-preferences .pip-toggle{margin-top:3px;border:0;box-sizing:border-box}.pip-preferences .pip-toggle:disabled{opacity:.45;cursor:not-allowed}
.pip-preferences{margin-block:24px}.pip-preferences header{display:flex;gap:14px;align-items:center}.pip-preferences-mark{width:44px;height:44px;border-radius:12px;display:grid;place-items:center;background:var(--surface-hover);color:var(--text-secondary);flex-shrink:0}.pip-preferences header p{margin-top:5px;color:var(--muted);font-size:12px;line-height:1.7}.pip-preferences .setting-row>div{max-width:620px}.pip-toggle{width:42px;height:24px;border-radius:var(--radius-pill);background:var(--border-strong);padding:3px;flex-shrink:0;transition:background-color var(--motion-hover) var(--ease-standard)}.pip-toggle span{display:block;width:18px;height:18px;border-radius:50%;background:var(--text-primary);transition:transform var(--motion-hover) var(--ease-standard)}.pip-toggle[aria-checked=true]{background:var(--primary)}.pip-toggle[aria-checked=true] span{transform:translate3d(18px,0,0);background:var(--on-primary)}.pip-toggle:active{transform:scale(.96)}.pip-toggle:focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}.pip-preferences footer{display:flex;align-items:flex-start;gap:8px;color:var(--subdued);font-size:11px;line-height:1.8;padding-top:16px}.pip-preferences footer svg{margin-top:3px;flex-shrink:0}.pip-setting-notice{color:var(--warning);font-size:12px;line-height:1.7;margin-top:12px}@media(prefers-reduced-motion:reduce){.pip-toggle,.pip-toggle span{transition:none}.pip-toggle:active{transform:none}}
</style>
