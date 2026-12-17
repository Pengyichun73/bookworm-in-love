<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { user } from '../api'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const auth = useAuthStore()
const loading = ref(true)
const submitting = ref(false)
const error = ref('')
const done = ref(false)
const preview = ref<Record<string, unknown>>({})
const previewId = computed(() => typeof route.query.preview === 'string' ? route.query.preview : '')
const loginTarget = computed(() => `/login?redirect=${encodeURIComponent(route.fullPath)}`)

onMounted(async () => {
  await auth.initialize()
  if (!previewId.value || !auth.isAuthenticated) { loading.value = false; return }
  try { preview.value = (await user.getMcpLibraryPreview(previewId.value)).data }
  catch (failure) { error.value = failure instanceof Error ? failure.message : '无法读取这次修改。' }
  finally { loading.value = false }
})

async function approve() {
  if (!previewId.value || submitting.value) return
  submitting.value = true
  error.value = ''
  try {
    preview.value = (await user.approveMcpLibraryPreview(previewId.value)).data
    done.value = true
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '修改未执行。'
    submitting.value = false
  }
}
</script>

<template>
  <main class="mcp-confirm">
    <section>
      <span>ACCOUNT CHANGE</span>
      <h1>确认这一项账号操作</h1>
      <p v-if="loading">正在读取确认内容…</p>
      <p v-else-if="!previewId">确认链接无效。</p>
      <p v-else-if="!auth.isAuthenticated">请先登录发起这次修改的恋上听书账号。</p>
      <template v-else-if="!error">
        <p>{{ preview.operation }}：{{ preview.title }}</p>
        <p>{{ preview.warning || '只处理这一项。模型不能代替你确认，10 分钟内未确认即失效。' }}</p>
        <button v-if="!done" type="button" :disabled="submitting" @click="approve">{{ submitting ? '正在执行…' : '确认执行' }}</button>
        <p v-else>已执行。{{ preview.changed === false ? '目标状态没有变化。' : '' }}</p>
      </template>
      <p v-if="error">{{ error }}</p>
      <RouterLink v-if="!auth.isAuthenticated" :to="loginTarget">前往登录</RouterLink>
    </section>
  </main>
</template>

<style scoped>
.mcp-confirm { min-height: 100%; display: grid; place-items: center; padding: 32px 16px; background: #07080a; color: rgba(255,255,255,.92); }
section { width: min(560px, 100%); display: grid; gap: 14px; padding: 28px; border: 1px solid rgba(255,255,255,.08); border-radius: 24px; background: #121212; }
h1 { margin: 0; font-size: 32px; letter-spacing: -.03em; }
p { margin: 0; color: rgba(255,255,255,.68); line-height: 1.7; }
button { justify-self: start; min-height: 42px; padding: 0 16px; border: 0; border-radius: 999px; background: #fff; color: #111; }
</style>
