<script setup lang="ts">
import { computed } from 'vue';
import type { CatalogEvidence, MediaCard } from '../../api/ai/interfaces';
import AiMediaArtwork from './AiMediaArtwork.vue';
import AppIcon from '../AppIcon.vue';
import { safeContentPath } from './navigation';

const props = defineProps<{ evidence: CatalogEvidence[]; clarification?: boolean; mediaCards?: MediaCard[]; rankedPaths?: string[] }>();
const artwork = computed(() => new Map(props.mediaCards?.map(card => [card.path, card])));
const cards = computed(() => {
  const seen = new Set<string>(props.rankedPaths);
  const entries = props.evidence.filter(item => {
    const destination = safeContentPath(item.path);
    if (!destination || !['catalog', 'creator', 'ranking', 'listening'].includes(item.source) || seen.has(destination)) return false;
    seen.add(destination);
    return true;
  });
  const extra = (props.mediaCards || []).filter(card => {
    if (!safeContentPath(card.path) || seen.has(card.path)) return false;
    seen.add(card.path);
    return true;
  }).map(card => ({ path: card.path, title: card.title, source: card.kind, text: '' }));
  return [...entries, ...extra];
});
const sources: Record<string, string> = { catalog: '公开专辑资料', creator: '公开创作者资料', ranking: '排行榜接口', listening: '收听上下文', album: '专辑', track: '声音' };
</script>

<template>
  <section v-if="cards.length || evidence.length" class="evidence" :aria-label="clarification ? '待确认的公开资料候选' : '公开资料'">
    <p v-if="clarification && cards.length" class="clarification">请核对候选的名称和来源，打开对应页面后继续提问。打开页面不会自动播放或购买。</p>
    <ul v-if="cards.length" class="evidence-cards">
      <li v-for="(item, index) in cards" :key="item.path">
        <RouterLink class="evidence-card" :to="item.path">
          <AiMediaArtwork v-if="artwork.has(item.path)" :card="artwork.get(item.path)!" />
          <span v-else class="evidence-icon"><AppIcon :name="item.path.startsWith('/creator/') ? 'User' : item.path.startsWith('/track/') ? 'AudioLines' : 'BookOpen'" :size="18" /></span>
          <span class="ai-media-body">
            <small v-if="clarification" class="candidate-index">候选 {{ index + 1 }}</small>
            <strong :title="item.title">{{ item.title }}</strong>
            <small v-if="item.path.startsWith('/track/') && item.source === 'catalog' && item.text" :title="item.text">{{ item.text }}</small>
            <small v-if="artwork.get(item.path)?.creator || artwork.get(item.path)?.meta">{{ [artwork.get(item.path)?.creator, artwork.get(item.path)?.meta].filter(Boolean).join(' · ') }}</small>
            <small v-else>{{ item.source === 'catalog' && item.path.startsWith('/track/') ? '公开声音资料' : sources[item.source] }}</small>
          </span><AppIcon name="ArrowUpRight" :size="15" />
        </RouterLink>
      </li>
    </ul>
    <details v-for="(item, index) in evidence" :key="`${item.source}-${index}`"><summary>{{ item.title || '业务资料' }} · 来源详情</summary><p>{{ item.text }}</p></details>
  </section>
</template>

<style scoped>
.evidence{margin-top:10px}
.clarification{font-size:calc(12px * var(--font-scale,1));line-height:var(--body-leading,1.8);color:var(--muted);margin:0 0 10px}
.evidence-cards{list-style:none;display:grid;gap:10px;margin:0;padding:0}
.evidence-card{display:flex;align-items:center;gap:12px;padding:10px 12px;border-radius:8px;background:#1a1a1a;border:1px solid rgba(255,255,255,.08);transition:background-color var(--motion-fast),border-color var(--motion-fast)}
.evidence-card:hover,.evidence-card:focus-within{background:#232323;border-color:rgba(255,255,255,.14)}
.evidence-icon{width:58px;height:58px;flex-shrink:0;display:grid;place-items:center;border-radius:6px;background:#242424;color:var(--muted)}
.ai-media-body{flex:1;min-width:0;display:flex;flex-direction:column;gap:4px}
.ai-media-body strong{font-size:13.5px;font-weight:600;color:#fff;line-height:1.5}
.ai-media-body small{font-size:12px;color:#b3b3b3;font-variant-numeric:tabular-nums}
.ai-media-body .candidate-index{color:var(--primary);font-size:11px;font-weight:650}
.ai-media-body strong,.ai-media-body small{overflow:hidden;white-space:nowrap;text-overflow:ellipsis}
.evidence-card>svg{flex-shrink:0;color:var(--muted)}
details{margin-top:9px;font-size:12px;color:var(--muted)}summary{cursor:pointer;overflow-wrap:anywhere}details p{line-height:1.8;white-space:pre-wrap;overflow-wrap:anywhere;margin:7px 0 0}
a:focus-visible,summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
@container ai-panel (min-width:520px){.evidence-cards{grid-template-columns:repeat(2,minmax(0,1fr))}}
@media(prefers-reduced-motion:reduce){.evidence-card{transition:none}}
</style>
