<script setup lang="ts">
import { useVisualPreferencesStore, type VisualPreferences } from '../stores/visualPreferences';
const visual = useVisualPreferencesStore();
const controls: { key: keyof VisualPreferences; title: string; description: string }[] = [
  { key: 'canvasEnabled', title: '动态视频背景', description: '关闭后停止自定义背景视频；静态图片和封面仍保留。' },
  { key: 'ambientColorEnabled', title: '封面氛围取色', description: '关闭后封面取色背景使用纯暗色；自定义图片不受影响。' },
  { key: 'reducedMotion', title: '减弱动态效果', description: '关闭视频与装饰动画，减少界面过渡。系统减动效开启时同样生效。' },
];
</script>

<template>
  <section class="settings-panel visual-settings" aria-labelledby="visual-settings-title" :aria-busy="visual.loading || visual.saving">
    <h2 id="visual-settings-title">背景与动态效果</h2>
    <p>{{ visual.account ? '当前账号设置，调整即时预览，点击保存后同步到其他设备。' : '游客设置仅保存到此浏览器，登录时读取账号设置。' }}</p>
    <div v-for="control in controls" :key="control.key" class="visual-setting-row">
      <div><strong :id="`visual-${control.key}`">{{ control.title }}</strong><p :id="`visual-help-${control.key}`">{{ control.description }}</p></div>
      <button type="button" role="switch" :aria-checked="visual.values[control.key]" :aria-labelledby="`visual-${control.key}`" :aria-describedby="`visual-help-${control.key}`" :disabled="!visual.canEdit" @click="visual.toggle(control.key)"><span /></button>
    </div>
    <p v-if="visual.effectiveReducedMotion">减动效当前已生效（账号设置或系统偏好）。</p>
    <p v-if="visual.error" role="alert">{{ visual.error }}</p>
    <p v-else role="status">{{ visual.loading ? '正在读取账号偏好…' : visual.message }}</p>
    <div v-if="visual.account" class="visual-setting-actions">
      <button class="primary-button" :disabled="!visual.canEdit || !visual.dirty" @click="visual.save()">{{ visual.saving ? '正在保存…' : '保存视觉设置' }}</button>
      <button class="secondary-button" :disabled="visual.loading || visual.saving" @click="visual.reload()">重新读取</button>
    </div>
  </section>
</template>

<style scoped>
.visual-settings>p,.visual-setting-row p{color:var(--muted);font-size:13px;line-height:1.7}.visual-setting-row{display:flex;align-items:center;gap:20px;padding:16px 0;border-bottom:1px solid var(--line)}.visual-setting-row>div{flex:1;min-width:0}.visual-setting-row strong{font-size:14px}.visual-setting-row p{margin:6px 0 0}.visual-setting-row>button{flex:none;width:42px;height:24px;padding:3px;border-radius:20px;background:var(--hover)}.visual-setting-row>button span{display:block;width:18px;height:18px;border-radius:50%;background:#fff;transition:transform 150ms ease}.visual-setting-row>button[aria-checked=true]{background:var(--primary)}.visual-setting-row>button[aria-checked=true] span{transform:translateX(18px)}.visual-setting-row>button:focus-visible{outline:2px solid #fff;outline-offset:4px}.visual-setting-row>button:disabled{opacity:.5}.visual-setting-actions{display:flex;gap:12px;flex-wrap:wrap;margin-top:16px}
</style>
