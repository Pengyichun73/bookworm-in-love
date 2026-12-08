<script setup lang="ts">
import { computed, onBeforeUnmount } from 'vue';
import type { CatalogEvidence } from '../../api/ai/interfaces';
import AppIcon from '../AppIcon.vue';
import { safeContentPath } from './navigation';

const props = defineProps<{ evidence: CatalogEvidence[]; clarification?: boolean }>();
const cards = computed(() => {
  const seen = new Set<string>();
  return props.evidence.filter(item => {
    const destination = safeContentPath(item.path);
    if (!destination || !['catalog', 'creator', 'ranking'].includes(item.source) || seen.has(destination)) return false;
    seen.add(destination);
    return true;
  });
});
const sources: Record<string, string> = { catalog: '公开专辑资料', creator: '公开创作者资料', ranking: '排行榜接口' };
let frame = 0;
function spotlight(event: PointerEvent) {
  if (matchMedia('(prefers-reduced-motion:reduce)').matches || event.pointerType !== 'mouse') return;
  const target = event.currentTarget as HTMLElement;
  cancelAnimationFrame(frame);
  frame = requestAnimationFrame(() => {
    if (!target.isConnected) return;
    const bounds = target.getBoundingClientRect();
    target.style.setProperty('--spot-x', `${event.clientX - bounds.left}px`);
    target.style.setProperty('--spot-y', `${event.clientY - bounds.top}px`);
  });
}
onBeforeUnmount(() => cancelAnimationFrame(frame));
</script>

<template>
  <section v-if="evidence.length" class="evidence" :aria-label="clarification ? '待确认的公开资料候选' : '公开业务资料'">
    <p v-if="clarification" class="clarification">请选择对应作品或创作者，进入页面后继续提问。打开页面不会自动播放或购买。</p>
    <ul v-if="cards.length" class="evidence-cards">
      <li v-for="item in cards" :key="item.path">
        <RouterLink class="evidence-card" :to="item.path" @pointermove="spotlight"><span class="evidence-icon"><AppIcon :name="item.path.startsWith('/creator/') ? 'User' : item.path.startsWith('/track/') ? 'AudioLines' : 'BookOpen'" :size="18" /></span><span class="identity"><small>{{ sources[item.source] }}</small><strong>{{ item.title }}</strong></span><AppIcon name="ArrowUpRight" :size="15" /></RouterLink>
      </li>
    </ul>
    <details v-for="(item, index) in evidence" :key="`${item.source}-${index}`"><summary>{{ item.title || '业务资料' }} · 来源详情</summary><p>{{ item.text }}</p></details>
  </section>
</template>

<style scoped>
.evidence{margin-top:10px}.clarification{font-size:11px;line-height:1.8;color:var(--muted);margin:0 0 10px}ul{list-style:none;display:grid;gap:7px;margin:0;padding:0}.evidence-card{display:flex;align-items:center;gap:10px;border:1px solid var(--line);border-radius:10px;padding:11px;background:var(--raised)}.evidence-card:hover{border-color:var(--primary)}.evidence-icon{width:34px;height:34px;flex-shrink:0;display:grid;place-items:center;border-radius:8px;background:var(--accent-soft);color:var(--primary)}.identity{flex:1;min-width:0}.identity small{display:block;color:var(--muted);font-size:10px;margin-bottom:5px}.identity strong{display:block;font-size:12px;line-height:1.6;overflow-wrap:anywhere}.evidence-card>svg{flex-shrink:0;color:var(--primary)}details{margin-top:9px;font-size:11px;color:var(--muted)}summary{cursor:pointer;overflow-wrap:anywhere}details p{line-height:1.8;white-space:pre-wrap;overflow-wrap:anywhere;margin:7px 0 0}a:focus-visible,summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.evidence-cards{gap:10px}.evidence-card{background:var(--surface-elevated);border:1px solid var(--border-subtle);transition:background-color var(--motion-fast),border-color var(--motion-fast)}.evidence-card:hover,.evidence-card:focus-within{background:radial-gradient(ellipse at 25% 0%,#ffffff0b,transparent 70%),var(--surface-elevated);border-color:var(--border-strong)}.identity strong{font-size:14px}.identity small,details{font-size:12px}.identity small,.evidence-card>svg{color:var(--muted)}@container ai-panel (min-width:520px){.evidence-cards{display:grid;grid-template-columns:repeat(2,minmax(0,1fr))}}@media(prefers-reduced-motion:reduce){.evidence-card{transition:none}}
.evidence-card:hover{background:radial-gradient(180px circle at var(--spot-x,25%) var(--spot-y,0px),#ffffff0c,transparent 75%),var(--surface-elevated)}.clarification{font-size:calc(12px * var(--font-scale,1));line-height:var(--body-leading,1.8)}.identity strong{font-size:calc(14px * var(--font-scale,1));line-height:var(--body-leading,1.6)}
</style>
