<script setup lang="ts">
import { computed } from 'vue';
import { Key, Copy, Disc3, Download, FileText, House, ChevronLeft, GripVertical, Moon, Quote, Sparkles, Timer, Waves, Maximize2, Minimize2, PanelLeftClose, PanelLeftOpen, PanelRightClose, PanelRightOpen } from 'lucide-vue-next';
import { ArrowLeft, ArrowRight, ArrowUpRight, AudioLines, BarChart3, Bell, BookOpen, Check, ChevronDown, ChevronRight, CircleAlert, Clock, Compass, Eye, EyeOff, Filter, Headphones, Heart, History, LayoutGrid, Library, ListMusic, LoaderCircle, Lock, LogOut, Menu, MessageCircle, Mic, MoreHorizontal, Pause, Pencil, Play, Plus, QrCode, Radio, Repeat, RotateCcw, RotateCw, Search, Settings, ShieldCheck, SkipBack, SkipForward, SlidersHorizontal, Trash2, Upload, User, Volume2, VolumeX, X } from 'lucide-vue-next';

const props = withDefaults(defineProps<{ name: string; size?: number; strokeWidth?: number }>(), { size: 20, strokeWidth: 1.8 });
const icons: Record<string, typeof Play> = { ArrowLeft, ArrowRight, ArrowUpRight, AudioLines, BarChart3, Bell, BookOpen, Check, ChevronDown, ChevronRight, CircleAlert, Clock, Compass, Eye, EyeOff, Filter, Headphones, Heart, History, LayoutGrid, Library, ListMusic, LoaderCircle, Lock, LogOut, Menu, MessageCircle, Mic, MoreHorizontal, Pause, Pencil, Play, Plus, QrCode, Radio, Repeat, RotateCcw, RotateCw, Search, Settings, ShieldCheck, SkipBack, SkipForward, SlidersHorizontal, Trash2, Upload, User, Volume2, VolumeX, X };
const viewIcons: Record<string, typeof Play> = { Key, Copy, Disc3, Download, FileText, House, ChevronLeft, GripVertical, Moon, Quote, Sparkles, Timer, Waves, Maximize2, Minimize2, PanelLeftClose, PanelLeftOpen, PanelRightClose, PanelRightOpen };
const icon = computed(() => icons[props.name] || viewIcons[props.name] || Headphones);
</script>

<template><component :is="icon" :size="size" :stroke-width="strokeWidth" aria-hidden="true" /></template>
