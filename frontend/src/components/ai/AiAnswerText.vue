<script setup lang="ts">
import { computed } from 'vue';

const props = defineProps<{ content: string; formatSteps?: boolean }>();
const blocks = computed(() => {
  const result: { text?: string; steps?: { ordinal: number; text: string }[] }[] = [];
  for (const line of props.content.split('\n')) {
    const step = props.formatSteps ? /^\s*(\d{1,2})[.、．)]\s+(.+)$/.exec(line) : null;
    const previous = result.at(-1);
    if (step && Number(step[1]) > 0) {
      const value = { ordinal: Number(step[1]), text: step[2] };
      if (previous?.steps) previous.steps.push(value);
      else result.push({ steps: [value] });
    } else if (previous && previous.text !== undefined) previous.text += '\n' + line;
    else result.push({ text: line });
  }
  return result;
});
</script>

<template><div class="answer-text"><template v-for="(block, index) in blocks" :key="index"><ol v-if="block.steps"><li v-for="(step, stepIndex) in block.steps" :key="stepIndex" :value="step.ordinal">{{ step.text }}</li></ol><p v-else>{{ block.text }}</p></template></div></template>

<style scoped>
.answer-text{font-size:13px;line-height:1.9;white-space:pre-wrap;overflow-wrap:anywhere;margin:0}
.answer-text p{margin:0}.answer-text ol{margin:8px 0;padding-left:24px}.answer-text li+li{margin-top:5px}.answer-text li::marker{font-variant-numeric:tabular-nums;color:var(--muted)}
</style>
