<script setup lang="ts">
import { computed } from 'vue';
import { ArrowLeft, ArrowRight, ArrowUpRight, AudioLines, BarChart3, Bell, BookOpen, Check, ChevronDown, ChevronRight, Clock, Compass, Filter, Headphones, Heart, History, LayoutGrid, Library, ListMusic, LoaderCircle, Menu, MessageCircle, Mic, MoreHorizontal, Pause, Play, Plus, Radio, Repeat, RotateCcw, RotateCw, Search, Settings, SkipBack, SkipForward, Upload, User, Volume2, VolumeX, X } from 'lucide-vue-next';

const props = withDefaults(defineProps<{ name: string; size?: number; strokeWidth?: number }>(), { size: 20, strokeWidth: 1.8 });
const icons: Record<string, typeof Play> = { ArrowLeft, ArrowRight, ArrowUpRight, AudioLines, BarChart3, Bell, BookOpen, Check, ChevronDown, ChevronRight, Clock, Compass, Filter, Headphones, Heart, History, LayoutGrid, Library, ListMusic, LoaderCircle, Menu, MessageCircle, Mic, MoreHorizontal, Pause, Play, Plus, Radio, Repeat, RotateCcw, RotateCw, Search, Settings, SkipBack, SkipForward, Upload, User, Volume2, VolumeX, X };
const icon = computed(() => icons[props.name] || Headphones);
</script>

<template><component :is="icon" :size="size" :stroke-width="strokeWidth" aria-hidden="true" /></template>
