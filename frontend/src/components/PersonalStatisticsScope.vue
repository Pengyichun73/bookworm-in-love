<script setup lang="ts">
import { computed } from 'vue';
import type { ProfileOverview } from '../api/user/interfaces';
import { useLibraryStore } from '../stores/library';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ overview: ProfileOverview | null; loadedAt: number | null; loading: boolean }>();
const library = useLibraryStore();
const latest = computed(() => props.overview && !props.overview.unavailableSections.includes('recentListens') ? props.overview.recentListens[0] : undefined);
function position(value: number | null | undefined) { return typeof value === 'number' && Number.isFinite(value) && value >= 0 ? formatTime(value) : '未知'; }
function date(value: string | null | undefined) { const time = value ? new Date(value).getTime() : NaN; return Number.isFinite(time) ? new Date(time).toLocaleString('zh-CN') : '更新时间未知'; }
</script>
<template>
  <section class="personal-statistics-scope" aria-labelledby="personal-statistics-title"><header><h2 id="personal-statistics-title"><AppIcon name="BarChart3" :size="19" />记录与统计口径</h2><small>{{ loading ? '正在读取云端资料' : loadedAt ? `本页接收于 ${new Date(loadedAt).toLocaleString('zh-CN')}` : '尚未取得云端资料' }}</small></header>
    <div class="statistics-sources"><article><h3>当前浏览器共享记录</h3><dl><dt>本地收藏专辑</dt><dd>{{ library.savedStorageError ? '未知' : library.saved.length }}</dd><dt>本机历史专辑</dt><dd>{{ library.historyStorageError ? '未知' : library.history.length }}</dd></dl><p>来源为本地书架。历史按专辑去重，最多保留 60 条，可能包含演示内容；共享于此浏览器，不归属于当前登录账号，也不是完整播放次数。</p></article><article><h3>当前账号最近云端断点</h3><template v-if="latest"><RouterLink :to="`/track/${latest.trackId}`">{{ latest.title }}</RouterLink><p>最后记录位置 {{ position(latest.position) }} / 音频时长 {{ position(latest.duration) }}</p><p>{{ date(latest.updatedAt) }} · {{ latest.available ? '目录内容存在，播放时仍需重新鉴权' : '内容暂不可用，断点记录仍保留' }}</p></template><p v-else>{{ loading ? '正在读取…' : !overview || overview.unavailableSections.includes('recentListens') ? '来源不可用或尚未读取，不以零值代替。' : '当前账号尚无可展示的云端断点。' }}</p></article></div>
    <details><summary>查看云端指标定义</summary><ul><li>订阅与收藏：现有 MongoDB 中当前用户的订阅/收藏记录条数。</li><li>声音断点记录：当前用户可见、声音 ID 大于 0 的进度记录条数。每声音记录最后位置，不代表播放次数或完整听完数量。</li><li>已购内容：MySQL 中未删除的专辑权益与声音权益记录之和，不是订单数、VIP 次数或消费金额。</li><li>创作专辑：当前用户未删除的专辑条数，包含非公开作品。公开作品列表只展示接口返回的最近最多 6 项，不能作为全部创作数。</li><li>任何来源失败时显示“—”或“未知”。现有数据不能证明真实累计收听时长、日期趋势或全书完成率，因此不生成这些统计。</li></ul></details>
  </section>
</template>
<style scoped>
.personal-statistics-scope{padding:22px;margin:24px 0 30px;border:1px solid var(--line);border-radius:var(--radius-panel);background:var(--surface-elevated)}.personal-statistics-scope>header{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:12px}.personal-statistics-scope h2{display:flex;align-items:center;gap:8px;font-size:19px}.personal-statistics-scope h2 svg{color:var(--primary)}.personal-statistics-scope small{font-size:11px;color:var(--muted)}.statistics-sources{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:22px;margin-top:20px}.statistics-sources article{min-width:0}.statistics-sources h3{font-size:13px;margin-bottom:12px}.statistics-sources dl{display:grid;grid-template-columns:minmax(0,1fr) auto;gap:8px;font-size:12px}.statistics-sources dd{margin:0;font-variant-numeric:tabular-nums}.statistics-sources p,.personal-statistics-scope li{font-size:11px;line-height:1.8;color:var(--muted);overflow-wrap:anywhere;margin-top:8px}.statistics-sources a{font-size:13px;overflow-wrap:anywhere}.statistics-sources a:hover{text-decoration:underline}.personal-statistics-scope details{margin-top:18px;border-top:1px solid var(--line);padding-top:14px}.personal-statistics-scope summary{font-size:12px;cursor:pointer}.personal-statistics-scope ul{padding-left:18px}.personal-statistics-scope :is(a,summary):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
@media(max-width:720px){.personal-statistics-scope{padding:18px 16px}.statistics-sources{grid-template-columns:1fr;gap:20px}}
</style>
