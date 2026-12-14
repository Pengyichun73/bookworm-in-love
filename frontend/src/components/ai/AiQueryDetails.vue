<script setup lang="ts">
import type { AiChatResponse } from '../../api/ai/interfaces';

defineProps<{ response: AiChatResponse }>();
const modes: Record<string, string> = { business: '业务接口直接查询', vector: '向量检索', keyword: '关键词检索', hybrid: '关键词与向量混合检索', 'transcript-excerpt': '当前声音的局部字幕摘录', 'audio-extractive': '当前声音的受控原文摘录（无模型生成）', 'audio-semantic': '审核字幕语义分析（生成式）', 'audio-semantic-cache': '已复核来源的语义分析缓存' };
const tools: Record<string, string> = { getPublicCategories: '公开分类', getRankingList: '排行榜接口', queryCatalog: '公开专辑目录', queryPublicSongs: '公开曲库与演唱署名', searchPublicSongCandidates: '已复核的曲目语义候选', queryPublicCreators: '公开创作者目录', queryPublishedTranscript: '当前已发布字幕及公开资格复核', queryPublicFaq: '当前有效的平台FAQ原文' };
</script>

<template>
  <details class="query-details"><summary>查询详情</summary><p>{{ modes[response.retrievalMode] || '公开资料查询' }}<template v-if="Number.isFinite(response.latencyMs) && response.latencyMs >= 0"> · {{ (response.latencyMs / 1000).toFixed(1) }} 秒</template></p>
    <p v-if="response.toolsUsed?.includes('planPublicQuery')">本次使用模型理解查询意图，工具参数由后端校验；规划结果本身不作为回答证据。</p>
    <p v-if="response.toolsUsed?.includes('queryPublicFaq')">正文采用平台FAQ原文，没有生成或改写答案；引用仍需核对适用范围。</p>
    <p v-else-if="response.retrievalMode === 'keyword'">当前为关键词检索，不能据此判断向量库已完成同步。</p>
    <p v-if="response.hydeUsed">本次使用了一次 HyDE 查询扩展；假设文本不作为回答证据。</p>
    <p v-if="response.toolsUsed?.some(tool => tool !== 'planPublicQuery')">数据源：{{ response.toolsUsed.filter(tool => tool !== 'planPublicQuery').map(tool => tools[tool] || '其他只读来源').join('、') }}</p>
    <p v-if="response.citations.length">引用数量与排序分不代表答案准确率。</p>
    <p v-if="response.traceId" class="trace">追溯号：{{ response.traceId }}</p>
  </details>
</template>

<style scoped>
.query-details{margin-top:10px;font-size:calc(12px * var(--font-scale,1));color:var(--muted)}summary{cursor:pointer}p{line-height:var(--body-leading,1.8);margin:7px 0 0}.trace{font-size:12px;overflow-wrap:anywhere;font-variant-numeric:tabular-nums}summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
