<script setup lang="ts">
import { computed } from 'vue';
import { listeningScenes, useAppearanceStore } from '../stores/appearance';
import ListeningBackdrop from './ListeningBackdrop.vue';
import ListeningArtwork from './ListeningArtwork.vue';
import AppIcon from './AppIcon.vue';
import TypographySettings from './TypographySettings.vue';

const appearance = useAppearanceStore();
const selected = computed(() => listeningScenes.find(item => item.id === appearance.scene)!);
</script>

<template>
  <section id="listening-appearance" class="settings-panel appearance-settings" aria-labelledby="appearance-title">
    <header class="appearance-heading"><div><span class="eyebrow">A LITTLE ATMOSPHERE</span><h2 id="appearance-title">给声音，一点氛围</h2><p>六款光影与三幅原创摄影声景，用于封面、歌词与沉浸模式；顶部简介保留专辑专属背景。</p></div><span class="appearance-local">仅此浏览器</span></header>
    <div class="appearance-layout">
      <div class="appearance-preview">
        <ListeningBackdrop :scene="appearance.scene" :motion="false" :active="false" />
        <div class="preview-copy"><span class="preview-label">静态样式预览</span><ListeningArtwork v-if="selected.id === 'vinyl-turntable' || selected.id === 'gallery-frame'" class="preview-artwork" :scene="selected.id" title="封面预览" :motion="false" :active="false" /><span v-else class="preview-record"><AppIcon name="AudioLines" :size="26" /></span><strong>{{ selected.name }}</strong><small>{{ selected.caption }}</small></div>
      </div>
      <div class="appearance-controls">
        <div class="appearance-mode" role="group" aria-label="背景选择方式"><button :aria-pressed="appearance.mode === 'fixed'" @click="appearance.mode = 'fixed'"><AppIcon name="Check" :size="14" />固定款式</button><button :aria-pressed="appearance.mode === 'random'" @click="appearance.mode = 'random'"><AppIcon name="RotateCw" :size="14" />随机出现</button></div>
        <p class="appearance-hint">{{ appearance.mode === 'random' ? '为每首声音随机分配背景，同一首在详情页和侧栏保持一致。' : '所有声音使用所选款式。动态效果可单独关闭。' }}</p>
        <div class="appearance-scenes" role="group" aria-label="背景款式（选择后固定使用）">
          <button v-for="scene in listeningScenes" :key="scene.id" :aria-pressed="appearance.mode === 'fixed' && appearance.scene === scene.id" @click="appearance.select(scene.id)"><span class="scene-swatch"><ListeningBackdrop :scene="scene.id" :motion="false" /><AppIcon v-if="appearance.mode === 'fixed' && appearance.scene === scene.id" name="Check" :size="15" /></span><span>{{ scene.name }}</span></button>
        </div>
        <label class="appearance-motion"><span><strong>轻柔动态</strong><small>缓慢流动；关闭后保留静态氛围。</small></span><input v-model="appearance.motion" type="checkbox" role="switch" aria-label="启用背景动态效果" /><span class="motion-switch" aria-hidden="true"></span></label>
        <p class="appearance-footnote">此处为静态样式预览。动态仅跟随正在收听的声音；暂停、切至后台或系统启用“减少动态效果”时保持静止。黑胶为装饰性旋转，不表示实际播放进度或节拍。</p>
      </div>
    </div>
    <TypographySettings />
  </section>
</template>

<style scoped>
.preview-artwork{width:96px;height:96px;flex-shrink:0;margin:12px 0}
.preview-artwork :deep(.artwork-fallback){padding:6px;gap:4px}.preview-artwork :deep(.artwork-fallback svg){width:24px;height:24px}.preview-artwork :deep(.artwork-fallback span){display:none}
.appearance-heading{display:flex;align-items:flex-start;justify-content:space-between;gap:16px;margin-bottom:26px}.appearance-heading .eyebrow{font-size:9px;letter-spacing:.18em;color:var(--muted)}.appearance-heading h2{font-size:23px;letter-spacing:-.04em;margin:9px 0}.appearance-heading p,.appearance-hint{font-size:12px;line-height:1.8;color:var(--muted)}.appearance-local{white-space:nowrap;font-size:10px;color:var(--muted);border:1px solid var(--line);padding:5px 9px;border-radius:20px}
.appearance-layout{display:grid;grid-template-columns:minmax(180px,.8fr) minmax(0,1.3fr);gap:28px}.appearance-preview{position:relative;isolation:isolate;overflow:hidden;border-radius:14px;min-height:270px;border:1px solid #ffffff14}.preview-copy{position:relative;z-index:1;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:12px;min-height:100%;padding:30px 20px;color:#fff;text-align:center}.preview-label{align-self:flex-start;font-size:9px;letter-spacing:.12em;color:#ffffffa6;position:absolute;top:18px;left:18px}.preview-record{display:grid;place-items:center;width:86px;height:86px;border-radius:50%;margin:20px 0 10px;background:repeating-radial-gradient(circle,#ffffff0a 0 2px,transparent 3px 8px);border:1px solid #ffffff3b;box-shadow:0 12px 30px #0003}.preview-copy>strong{font-size:22px;letter-spacing:-.04em}.preview-copy>small{font-size:11px;color:#ffffffb8}.appearance-controls{min-width:0}.appearance-mode{display:flex;gap:4px;padding:4px;border-radius:24px;background:var(--input-bg);width:fit-content;border:1px solid var(--line)}.appearance-mode>button{display:flex;gap:6px;align-items:center;padding:9px 15px;border-radius:20px;font-size:11px;color:var(--muted)}.appearance-mode>button[aria-pressed=true]{background:var(--text);color:var(--bg)}.appearance-hint{margin:13px 0 18px;min-height:42px}.appearance-scenes{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:10px}.appearance-scenes>button{display:grid;gap:8px;font-size:10px;line-height:1.5;color:var(--muted);text-align:center}.scene-swatch{position:relative;display:grid;place-items:center;height:56px;border-radius:8px;overflow:hidden;border:2px solid transparent;transition:transform var(--motion-hover) var(--ease-standard)}.scene-swatch>svg{position:relative;z-index:1;color:#fff}.appearance-scenes>button[aria-pressed=true]{color:var(--text)}.appearance-scenes>button[aria-pressed=true] .scene-swatch{border-color:var(--primary)}.appearance-scenes>button:hover .scene-swatch{transform:translateY(-2px);border-color:var(--muted)}.appearance-motion{display:flex;align-items:center;gap:12px;margin-top:22px;padding-top:18px;border-top:1px solid var(--line);cursor:pointer}.appearance-motion>span:first-child{flex:1}.appearance-motion strong{display:block;font-size:12px}.appearance-motion small{display:block;font-size:10px;line-height:1.7;margin-top:5px;color:var(--muted)}.appearance-motion>input{position:absolute;opacity:0;width:1px;height:1px}.motion-switch{width:36px;height:21px;flex-shrink:0;border-radius:15px;background:var(--hover);padding:3px;transition:background-color var(--motion-hover) var(--ease-standard)}.motion-switch:after{content:'';display:block;width:15px;height:15px;background:var(--text);border-radius:50%;transition:transform var(--motion-hover) var(--ease-standard)}.appearance-motion input:checked+.motion-switch{background:var(--primary)}.appearance-motion input:checked+.motion-switch:after{transform:translateX(15px);background:var(--on-primary)}.appearance-footnote{font-size:10px;line-height:1.8;margin-top:14px;color:var(--muted)}.appearance-settings button:focus-visible,.appearance-motion input:focus-visible+.motion-switch{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:700px){.appearance-layout{grid-template-columns:1fr;gap:22px}.appearance-preview{min-height:210px}.preview-copy{min-height:210px;padding:26px}.preview-record{width:64px;height:64px;margin:8px 0 0}.appearance-hint{min-height:0}.appearance-heading{flex-wrap:wrap}.appearance-heading h2{font-size:21px}.appearance-heading{margin-bottom:20px}}
@container main-canvas (max-width:700px){.appearance-layout{grid-template-columns:minmax(0,1fr);gap:22px}.appearance-preview{min-height:210px}.preview-copy{min-height:210px}.appearance-heading{flex-wrap:wrap}.appearance-hint{min-height:0}}
@media(prefers-reduced-motion:reduce){.scene-swatch,.motion-switch,.motion-switch:after{transition:none}.appearance-scenes>button:hover .scene-swatch{transform:none}}
</style>
