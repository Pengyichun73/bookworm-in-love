<script setup lang="ts">
import { usePageHelpTrigger, type SupportTopic } from '../../composables/usePageSupport';
const props = defineProps<{ topic: SupportTopic; label: string; inspect?: () => void }>();
const open = usePageHelpTrigger(() => props.topic, () => props.inspect);
</script>
<template><button type="button" class="text-link" aria-haspopup="dialog" @click="open">{{ label }}</button></template>
