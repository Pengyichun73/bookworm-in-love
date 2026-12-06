<script setup lang="ts">
defineProps<{
  history: boolean; collection: string; collections: { id: string; label: string; count: number | null }[];
  selecting: boolean; selectedCount: number; visibleCount: number; resultCount: number; pageSelected: boolean;
  confirming: boolean; selectedTitles: string[]; storageError: string; relationError: string;
}>();
const emit = defineEmits<{
  collection: [value: string]; toggle: []; page: []; clear: []; confirm: []; cancel: []; remove: []; export: [selected: boolean]; reload: [];
}>();
</script>

<template>
  <section class="local-library-tools" aria-label="本地集合与批量操作">
    <nav class="local-collections" aria-label="派生本地集合"><button v-for="item in collections" :key="item.id" type="button" :disabled="item.id !== 'all' && Boolean(relationError)" :aria-pressed="collection === item.id" @click="emit('collection', item.id)">{{ item.label }}<span>{{ item.count ?? '—' }}</span></button></nav>
    <p v-if="relationError" class="local-tools-note" role="status">集合关联来源暂不可用，不将其当作“没有记录”。{{ relationError }} <button type="button" @click="emit('reload')">重新读取</button></p>
    <p class="local-tools-note">{{ history ? '集合按当前本地收藏关系派生，不代表已完成专辑。' : '“无本机历史”仅指此浏览器没有对应记录，不代表从未收听。' }}</p>
    <div class="local-batch-actions"><button type="button" :aria-pressed="selecting" @click="emit('toggle')">{{ selecting ? '退出多选' : '多选管理' }}</button><button type="button" :disabled="!resultCount || Boolean(storageError)" @click="emit('export', false)">导出当前集合筛选结果 JSON（{{ resultCount }}）</button></div>
    <div v-if="selecting" class="local-batch-actions"><span role="status">跨页已选 {{ selectedCount }} 项</span><button type="button" :disabled="!visibleCount" @click="emit('page')">{{ pageSelected ? '取消选择本页' : '选择本页' }}</button><button type="button" :disabled="!selectedCount" @click="emit('clear')">清空选择</button><button type="button" :disabled="!selectedCount || Boolean(storageError)" @click="emit('export', true)">导出所选 JSON</button><button type="button" :disabled="!selectedCount || Boolean(storageError)" @click="emit('confirm')">移除所选</button></div>
    <section v-if="confirming" class="local-remove-confirm" aria-label="确认本地移除"><h2>移除 {{ selectedCount }} 项{{ history ? '本机历史' : '本地收藏' }}？</h2><ul><li v-for="(title, index) in selectedTitles.slice(0, 5)" :key="index">{{ title }}</li></ul><p v-if="selectedCount > 5">另有 {{ selectedCount - 5 }} 项。</p><p>仅修改此浏览器的共享本地记录，不删除专辑、音频、云端订阅、购买权益、书签或账号进度。{{ history ? '当前声音继续播放时可能重新记入本机历史。' : '移除收藏不会停止当前播放。' }}此操作没有自动撤销。</p><button type="button" @click="emit('cancel')">取消</button><button type="button" :disabled="!selectedCount || Boolean(storageError)" @click="emit('remove')">确认移除所选</button></section>
    <p v-if="storageError" class="local-tools-note" role="alert">{{ storageError }} <button type="button" @click="emit('reload')">重新读取</button></p>
  </section>
</template>

<style scoped>
.local-library-tools{display:grid;gap:10px;min-width:0}.local-collections,.local-batch-actions{display:flex;gap:8px;align-items:center;flex-wrap:wrap}.local-library-tools button{padding:8px 12px;min-height:36px;border-radius:999px;border:1px solid var(--line);background:var(--surface-elevated);color:var(--text);font-size:11px}.local-library-tools button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}.local-library-tools button:hover:not(:disabled){border-color:var(--muted)}.local-library-tools button:disabled{opacity:.4;cursor:not-allowed}.local-library-tools button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.local-collections button{display:flex;gap:8px;align-items:center}.local-collections span,.local-batch-actions>span{font-size:11px;font-variant-numeric:tabular-nums}.local-tools-note{color:var(--muted);font-size:11px;line-height:1.8;margin:0}.local-batch-actions>span{color:var(--muted)}.local-remove-confirm{padding:16px;border:1px solid var(--line);border-radius:10px;background:var(--surface-elevated);min-width:0}.local-remove-confirm h2{font-size:15px;margin:0 0 8px}.local-remove-confirm ul{padding-left:20px;font-size:12px;line-height:1.8;overflow-wrap:anywhere}.local-remove-confirm p{font-size:12px;line-height:1.8;color:var(--muted);margin:10px 0}.local-remove-confirm button+button{margin-left:8px}
@media(max-width:720px){.local-batch-actions{align-items:flex-start}.local-batch-actions>span{flex-basis:100%}}
</style>
