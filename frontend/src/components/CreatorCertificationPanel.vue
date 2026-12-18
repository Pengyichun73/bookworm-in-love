<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { certificationsApi, type Certification, type CertificationApplication } from '../api/certifications';
import { useAuthStore } from '../stores/auth';
import CreatorCertificationBadge from './CreatorCertificationBadge.vue';
import AppIcon from './AppIcon.vue';
const auth = useAuthStore();
const own = ref<Certification | null>(null);
const rows = ref<Certification[]>([]);
const busy = ref(false);
const loaded = ref(false);
const needsRefresh = ref(false);
const message = ref('');
const reasons = reactive<Record<number, string>>({});
const checked = reactive<Record<number, boolean>>({});
const admin = computed(() => auth.profile?.roles?.includes('SUPER_ADMIN'));
const labels = { pending: '待审核', approved: '已认证', rejected: '未通过', revoked: '已撤销' };
const form = reactive<CertificationApplication>({ revision: 0, type: 'singer', name: '', evidenceUrl: '', statement: '', confirmed: false });
let generation = 0;
watch(() => auth.profile?.id, () => {
  generation++; own.value = null; rows.value = []; loaded.value = false; busy.value = false; needsRefresh.value = false; message.value = '';
  Object.keys(reasons).forEach(key => delete reasons[Number(key)]);
  Object.keys(checked).forEach(key => delete checked[Number(key)]);
  Object.assign(form, { revision: 0, type: 'singer', name: '', evidenceUrl: '', statement: '', confirmed: false });
});
async function perform(action: (version: number) => Promise<void>, mutation = false) {
  if (busy.value || !auth.isAuthenticated || mutation && needsRefresh.value) return;
  const version = generation; busy.value = true; message.value = '';
  try { await action(version); }
  catch (error) { if (version === generation) {
    if (mutation) needsRefresh.value = true;
    message.value = mutation ? '提交结果待核对，请先刷新认证记录，不要重复提交。' : error instanceof Error ? error.message : '认证记录暂时无法读取，请稍后重试';
  } }
  finally { if (version === generation) busy.value = false; }
}
function load() { return perform(async version => {
  const result = await certificationsApi.own();
  if (version !== generation) return;
  own.value = result.data; loaded.value = true;
  if (own.value) Object.assign(form, { revision: own.value.revision, type: own.value.type, name: own.value.name, evidenceUrl: own.value.evidenceUrl, statement: own.value.statement, confirmed: false });
  if (admin.value) { const result = await certificationsApi.list(); if (version === generation) rows.value = result.data; }
  if (version === generation) needsRefresh.value = false;
}); }
function submit() { if (!loaded.value) return; return perform(async version => {
  const result = await certificationsApi.apply({ ...form });
  if (version !== generation) return;
  own.value = result.data; form.revision = result.data.revision; form.confirmed = false; message.value = '申请已保存，等待管理员核验。';
}, true); }
function review(row: Certification, decision: string) {
  if (!checked[row.id] || !reasons[row.id]?.trim()) return;
  return perform(async version => {
    const result = await certificationsApi.review(row.id, row.revision, decision, reasons[row.id]);
    if (version !== generation) return;
    rows.value = rows.value.map(item => item.id === row.id ? result.data : item);
    checked[row.id] = false; reasons[row.id] = ''; message.value = '审核决定已保存。';
  }, true);
}
function next() { return perform(async version => {
  const result = await certificationsApi.list(rows.value.at(-1)?.id || 0);
  if (version === generation) rows.value = result.data;
}); }
</script>
<template>
  <section class="settings-panel certification-panel">
    <header class="cert-heading"><div><span class="eyebrow">公开身份 · 人工核验</span><h2>歌手与官方账号认证</h2></div><span v-if="loaded" class="cert-status" :class="own?.status || 'unapplied'"><i />{{ own ? labels[own.status] : '未申请' }}</span></header>
    <p>认证用于核实公开身份，不授予管理权限，也不代表平台已审核所有作品版权。请提供公开证明链接，不要提交证件、人脸、密码或私密资料。</p>
    <button class="secondary-button" :disabled="busy || !auth.isAuthenticated" @click="load">{{ loaded ? '刷新认证记录' : '查看或申请认证' }}</button>
    <p v-if="message" role="status">{{ message }}</p>
    <template v-if="loaded">
      <div v-if="own" class="cert-current"><div><strong>{{ own.name }}</strong><CreatorCertificationBadge v-if="own.status === 'approved'" :key="own.revision" :user-id="own.id" /></div><p v-if="own.reason">{{ own.reason }}</p><small>更新于 {{ own.updatedAt || '时间未记录' }}</small></div>
      <form v-if="!own || ['rejected', 'revoked'].includes(own.status)" @submit.prevent="submit">
        <label>认证类型<select v-model="form.type"><option value="singer">歌手</option><option value="official">官方账号</option></select></label>
        <label>公开身份名称<input v-model="form.name" required maxlength="80" /></label>
        <div class="cert-preview"><span class="cert-preview-avatar"><AppIcon :name="form.type === 'singer' ? 'Mic' : 'ShieldCheck'" :size="22" /></span><div><strong>{{ form.name || '你的公开身份名称' }}</strong><CreatorCertificationBadge :preview-type="form.type" /><small>样式预览 · 不代表已获得认证</small></div></div>
        <label class="cert-wide">公开证明链接<input v-model="form.evidenceUrl" type="url" required maxlength="1000" placeholder="https://" /></label>
        <label class="cert-wide">身份与账号关联说明<textarea v-model="form.statement" required maxlength="1000" rows="3" placeholder="说明公开身份、证明来源及你与该账号的关联" /></label>
        <label class="cert-confirm"><input v-model="form.confirmed" type="checkbox" required />我确认资料真实，并有权代表该身份提交申请</label>
        <button class="primary-button" :disabled="busy || needsRefresh || !form.confirmed">提交申请</button>
      </form>
      <div v-if="admin" class="cert-reviews">
        <h3>认证审核</h3><p>人工核对证明与账号关联后再决定。证明链接仅作文本展示，不会自动访问。</p>
        <article v-for="row in rows" :key="row.id">
          <header class="cert-heading"><strong>{{ row.name }} · {{ row.type === 'singer' ? '歌手' : '官方账号' }}</strong><span class="cert-status" :class="row.status"><i />{{ labels[row.status] }}</span></header>
          <dl class="cert-checklist"><div><dt>申请账号</dt><dd>#{{ row.id }}</dd></div><div><dt>证明链接</dt><dd>{{ row.evidenceUrl }}</dd></div><div><dt>关联说明</dt><dd>{{ row.statement }}</dd></div></dl><p v-if="row.reason">上次说明：{{ row.reason }}</p>
          <template v-if="row.id !== auth.profile?.id && ['pending', 'approved'].includes(row.status)">
            <label>审核说明<textarea v-model="reasons[row.id]" maxlength="500" rows="2" /></label>
            <label class="cert-confirm"><input v-model="checked[row.id]" type="checkbox" />已人工核对身份、账号关联及本次决定</label>
            <div class="cert-actions">
              <button v-for="decision in (row.status === 'pending' ? ['approved', 'rejected'] : ['revoked'])" :key="decision" class="secondary-button" :disabled="busy || needsRefresh || !checked[row.id] || !reasons[row.id]?.trim()" @click="review(row, decision)">{{ decision === 'approved' ? '通过认证' : decision === 'rejected' ? '不予通过' : '撤销认证' }}</button>
            </div>
          </template>
        </article>
        <p v-if="!rows.length">当前页没有申请记录。</p>
        <button v-if="rows.length === 30" class="secondary-button" :disabled="busy" @click="next">下一页</button>
      </div>
    </template>
  </section>
</template>
<style scoped>
.certification-panel{min-width:0;font-variant-numeric:tabular-nums}.certification-panel>p,.cert-reviews>p{font-size:12px;color:var(--muted);line-height:1.8;margin:12px 0 18px}.cert-heading{display:flex;justify-content:space-between;align-items:center;gap:16px;flex-wrap:wrap}.cert-heading h2{margin:8px 0 0}.cert-status{display:inline-flex;align-items:center;gap:7px;white-space:nowrap;border-radius:999px;padding:6px 10px;font-size:11px;background:var(--surface-base);color:var(--muted);border:1px solid var(--border-subtle)}.cert-status i{width:5px;height:5px;border-radius:50%;background:currentColor}.cert-status.pending{color:#e2bd80}.cert-status.approved{color:var(--primary)}.cert-status.rejected,.cert-status.revoked{color:#ed8a8d}.certification-panel form,.certification-panel label{display:grid;gap:8px}.certification-panel form{grid-template-columns:minmax(0,1fr);gap:18px;margin-top:24px;max-width:none}.certification-panel label{font-size:12px;line-height:1.7;color:var(--muted);min-width:0}.certification-panel input:not([type=checkbox]),.certification-panel textarea,.certification-panel select{box-sizing:border-box;width:100%;min-height:44px;padding:12px;background:var(--surface-base);color:var(--text);border:1px solid var(--border-subtle);border-radius:8px;font:inherit}.certification-panel input[type=checkbox]{accent-color:var(--primary);flex-shrink:0;width:16px;height:16px}.certification-panel .cert-confirm{display:flex;align-items:flex-start;gap:10px;grid-column:1/-1}.cert-confirm input{margin-top:3px}.certification-panel form>.primary-button{justify-self:start;grid-column:1/-1}.cert-preview{grid-column:1/-1;display:flex;align-items:center;gap:16px;padding:20px;border-radius:12px;background:var(--surface-base);border:1px solid var(--border-subtle)}.cert-preview>div{display:flex;flex-wrap:wrap;align-items:center;gap:8px;min-width:0}.cert-preview strong{font-size:15px;overflow-wrap:anywhere}.cert-preview small{flex-basis:100%;font-size:11px;color:var(--muted)}.cert-preview-avatar{display:grid;place-items:center;width:48px;height:48px;flex-shrink:0;border-radius:50%;background:var(--surface-hover);color:var(--muted)}.cert-current{padding:20px;border-radius:12px;background:var(--surface-base);margin-top:18px}.cert-current>div{display:flex;align-items:center;gap:12px;flex-wrap:wrap}.cert-current p{font-size:13px;line-height:1.7;margin-top:8px}.cert-current>small{display:block;color:var(--muted);font-size:11px;margin-top:8px}.cert-reviews{margin-top:32px;padding-top:24px;border-top:1px solid var(--border-subtle)}.cert-reviews h3{font-size:18px}.cert-reviews article{padding:22px;background:var(--surface-base);border:1px solid var(--border-subtle);border-radius:12px;overflow-wrap:anywhere;margin-top:14px}.cert-reviews article>p{font-size:12px;line-height:1.8;margin-bottom:12px}.cert-reviews article>label{margin-top:16px}.cert-checklist{display:grid;gap:12px;font-size:12px;line-height:1.8;margin:18px 0}.cert-checklist>div{display:grid;grid-template-columns:80px minmax(0,1fr);gap:12px}.cert-checklist dt{color:var(--muted)}.cert-checklist dd{margin:0;white-space:pre-wrap}.cert-actions{display:flex;gap:10px;margin-top:16px;flex-wrap:wrap}.certification-panel :focus-visible{outline:2px solid #fff;outline-offset:3px}.certification-panel button:disabled{opacity:.45;cursor:not-allowed}
@container main-canvas (min-width:720px){.certification-panel form{grid-template-columns:repeat(2,minmax(0,1fr))}.cert-wide{grid-column:1/-1}}
@container main-canvas (max-width:520px){.cert-reviews article{padding:16px}.cert-checklist>div{grid-template-columns:1fr;gap:2px}}
@media(prefers-reduced-motion:reduce){.certification-panel :is(button,input,textarea,select){transition:none}}
</style>
