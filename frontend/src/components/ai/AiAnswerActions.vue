<script setup lang="ts">
import { computed, ref, watch } from 'vue';

const props = defineProps<{ traceId?: string; feedback?: boolean; pending?: boolean; legacy?: boolean }>();
const emit = defineEmits<{ copy: []; withdraw: []; feedback: [helpful: boolean, reason?: string] }>();
const showReason = ref(false);
const reason = ref('');
const recorded = computed(() => props.feedback !== undefined);
watch(() => props.traceId, () => { reason.value = ''; showReason.value = false; });
watch(() => props.feedback, () => { showReason.value = false; reason.value = ''; });
function submitNegative() { emit('feedback', false, reason.value.trim() || undefined); }
</script>

<template>
  <div class="answer-controls">
    <div class="actions">
      <button @click="emit('copy')">复制</button>
      <template v-if="traceId">
        <button :disabled="pending || feedback === true || (legacy && recorded)" @click="emit('feedback', true)">{{ feedback === true ? '已反馈有帮助' : '有帮助' }}</button>
        <button :disabled="pending || (legacy && recorded)" :aria-expanded="showReason" @click="showReason = !showReason">{{ feedback === false ? '已反馈待改进' : '待改进' }}</button>
        <button v-if="recorded && !legacy" :disabled="pending" @click="emit('withdraw')">撤销评价</button>
      </template>
    </div>
    <form v-if="showReason" class="reason-form" @submit.prevent="submitNegative"><label>哪里需要改进？<textarea v-model="reason" rows="2" maxlength="500" :disabled="pending" placeholder="可不填；请勿填写密码、Token 或私人订单信息。" /></label><div><small>{{ reason.length }}/500</small><button type="button" :disabled="pending" @click="showReason = false">取消</button><button type="submit" :disabled="pending">{{ pending ? '提交中…' : '提交反馈' }}</button></div></form>
  </div>
</template>

<style scoped>
.actions{display:flex;gap:14px;flex-wrap:wrap;margin-top:12px}button{font-size:10px;color:var(--muted)}button:hover{color:var(--primary)}button:disabled{opacity:.55;cursor:default}.reason-form{border:1px solid var(--line);padding:11px;border-radius:10px;margin-top:10px}label{font-size:11px;color:var(--muted);display:block}textarea{display:block;width:100%;box-sizing:border-box;resize:vertical;min-height:60px;margin-top:8px;padding:8px;background:var(--input-bg);color:var(--text);border:1px solid var(--line);border-radius:6px;font:inherit;line-height:1.7}.reason-form>div{display:flex;align-items:center;gap:12px;margin-top:9px}small{flex:1;color:var(--muted);font-size:10px;font-variant-numeric:tabular-nums}button:focus-visible,textarea:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
