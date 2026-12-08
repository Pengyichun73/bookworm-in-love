<script setup lang="ts">
withDefaults(defineProps<{ variant: 'album' | 'track' | 'feature' | 'cards' | 'creators' | 'rows' | 'lyrics' | 'cover' | 'message'; label?: string; count?: number }>(), { label: '正在加载内容', count: 5 });
</script>

<template>
  <div class="content-skeleton" :class="`skeleton-${variant}`" role="status" aria-busy="true">
    <span class="sr-only">{{ label }}</span>
    <div aria-hidden="true" class="skeleton-content">
      <template v-if="variant === 'album' || variant === 'track'">
        <div class="sk-block sk-breadcrumb"></div>
        <div class="sk-hero"><div class="sk-block sk-cover"></div><div class="sk-copy"><div class="sk-block sk-kicker"></div><div class="sk-block sk-title"></div><div class="sk-block sk-text"></div><div class="sk-block sk-text short"></div></div></div>
        <div class="sk-actions"><div class="sk-block sk-play"></div><div class="sk-block sk-action"></div></div>
        <div v-if="variant === 'track'" class="sk-track-layout"><div class="sk-stage"><div v-for="line in 3" :key="line" class="sk-block sk-verse" :class="{ short: line === 2 }"></div></div><div class="sk-info"><div v-for="line in 5" :key="line" class="sk-block sk-text" :class="{ short: line % 2 === 0 }"></div></div></div>
        <div v-else class="sk-rows"><div v-for="row in count" :key="row" class="sk-row"><span class="sk-block sk-number"></span><span class="sk-block sk-row-cover"></span><span class="sk-block sk-text"></span><span class="sk-block sk-duration"></span></div></div>
      </template>
      <div v-else-if="variant === 'feature'" class="sk-feature"><div class="sk-copy"><div class="sk-block sk-kicker"></div><div class="sk-block sk-title"></div><div class="sk-block sk-text"></div><div class="sk-block sk-action"></div></div><div class="sk-block sk-cover"></div></div>
      <div v-else-if="variant === 'cards' || variant === 'creators'" class="sk-cards" :class="variant === 'creators' ? 'sk-creators' : 'album-grid'"><div v-for="card in count" :key="card" class="sk-card"><div class="sk-block sk-cover"></div><div class="sk-block sk-text"></div><div class="sk-block sk-text short"></div></div></div>
      <div v-else-if="variant === 'rows'" class="sk-rows"><div v-for="row in count" :key="row" class="sk-row"><span class="sk-block sk-number"></span><span class="sk-block sk-row-cover"></span><span class="sk-block sk-text"></span><span class="sk-block sk-duration"></span></div></div>
      <div v-else-if="variant === 'cover'" class="sk-block sk-cover"></div>
      <div v-else-if="variant === 'lyrics'" class="sk-lyrics"><div v-for="line in 4" :key="line" class="sk-block sk-verse" :class="{ short: line % 2 === 0 }"></div></div>
      <div v-else class="sk-message"><div v-for="line in 3" :key="line" class="sk-block sk-text" :class="{ short: line === 3 }"></div></div>
    </div>
  </div>
</template>

<style scoped>
.content-skeleton{min-width:0;width:100%;color:var(--muted);pointer-events:none}.skeleton-content{min-width:0}.sk-block{position:relative;overflow:hidden;border-radius:var(--radius-control);background:var(--surface-hover)}.sk-block:after{content:'';position:absolute;inset:0;transform:translate3d(-100%,0,0);background:linear-gradient(90deg,transparent,rgba(255,255,255,.055),transparent);animation:skeleton-sweep 2.4s var(--ease-standard) infinite}
.sk-breadcrumb{width:28%;height:12px;margin-bottom:30px}.sk-hero{display:flex;align-items:flex-end;gap:28px;min-height:270px;padding:28px;background:var(--surface-elevated);border-radius:var(--radius-panel)}.sk-cover{width:210px;aspect-ratio:1;flex-shrink:0}.sk-copy{flex:1;min-width:0;display:grid;gap:18px}.sk-kicker{width:90px;height:12px}.sk-title{width:85%;height:clamp(32px,4vw,64px)}.sk-text{width:100%;height:13px}.short{width:62%}.sk-actions{display:flex;gap:22px;align-items:center;padding:24px 0}.sk-play{width:54px;height:54px;border-radius:var(--radius-round)}.sk-action{width:112px;height:38px;border-radius:var(--radius-pill)}.sk-row{display:grid;grid-template-columns:28px minmax(0,1fr) 44px;gap:18px;align-items:center;min-height:68px;padding:12px}.sk-number{width:20px;height:12px}.sk-duration{width:38px;height:12px}.sk-row .sk-text{max-width:70%}.sk-cards{margin-top:18px}.sk-card{padding:12px;display:grid;gap:13px;background:var(--surface-elevated);border-radius:var(--radius-card);min-width:0}.sk-card .sk-cover{width:100%}.sk-feature{min-height:300px;display:flex;align-items:center;gap:32px;padding:36px;background:var(--surface-elevated);border-radius:var(--radius-panel)}.sk-feature .sk-cover{width:160px}.sk-track-layout{display:grid;grid-template-columns:minmax(0,1fr) 290px;gap:22px}.sk-stage{height:650px;max-height:calc(100dvh - 220px);min-height:430px;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:35px;padding:32px;border-radius:var(--radius-panel);background:var(--surface-elevated)}.sk-verse{height:32px;width:82%;margin-inline:auto}.sk-info{align-self:start;display:grid;gap:24px;padding:25px;background:var(--surface-elevated);border-radius:var(--radius-panel)}.sk-lyrics{display:flex;flex-direction:column;justify-content:center;gap:32px;min-height:260px;height:100%;padding:30px 24px}.skeleton-lyrics{height:100%;min-height:0}.skeleton-lyrics>.skeleton-content{height:100%}.skeleton-cover,.skeleton-cover>.skeleton-content,.skeleton-cover .sk-cover{width:100%;height:100%;aspect-ratio:1}.sk-message{display:grid;gap:13px;padding:10px 0}.sk-message .sk-text{height:11px}
.sk-creators{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:16px}.sk-creators .sk-cover{border-radius:var(--radius-round)}
.skeleton-track .sk-cover{width:192px}.skeleton-track .sk-hero{padding:32px 28px;gap:25px}
@keyframes skeleton-sweep{to{transform:translate3d(100%,0,0)}}
@media(max-width:1050px){.sk-track-layout{grid-template-columns:minmax(0,1fr) 250px}.skeleton-track .sk-cover{width:155px}.skeleton-track .sk-hero{padding:26px 22px;min-height:240px}}
@media(max-width:800px){.sk-track-layout{grid-template-columns:1fr}.sk-info{display:none}.sk-stage{height:590px;max-height:none;min-height:0}}
@media(max-width:720px){.sk-breadcrumb{margin-bottom:20px}.sk-hero{padding:20px 16px;gap:16px;min-height:200px}.sk-cover{width:120px}.sk-title{height:32px}.sk-copy{gap:14px}.sk-feature{padding:24px;min-height:300px}.sk-feature>.sk-cover{display:none}.sk-feature .sk-title{width:90%;height:52px}.sk-card{padding:7px}.sk-row{gap:10px;padding-inline:4px}}
@media(max-width:480px){.skeleton-track .sk-hero{flex-direction:column;align-items:stretch;padding:26px 20px;gap:22px}.skeleton-track .sk-cover{width:176px;align-self:center}.sk-stage{height:560px}.sk-track-layout{gap:0}}
@media(max-width:600px){.sk-creators{grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}}
@media(min-width:721px){.sk-row{grid-template-columns:24px 40px minmax(0,1fr) 48px;gap:16px;min-height:56px;padding:8px 16px}.sk-row-cover{width:40px;height:40px;border-radius:4px}.sk-block{background:var(--surface-elevated)}.sk-block:after{background:linear-gradient(90deg,transparent,var(--surface-hover),transparent)}.sk-card{background:transparent}.sk-cards,.sk-creators{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,172px),1fr));gap:16px}.sk-hero{min-height:clamp(248px,28cqi,276px);padding:clamp(20px,2.4cqi,24px)}}
@media(max-width:720px){.sk-row-cover{display:none}}
</style>
