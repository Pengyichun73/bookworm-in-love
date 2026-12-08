<template><span class="playing-indicator" aria-hidden="true"><i></i><i></i><i></i></span></template>

<style scoped>
.playing-indicator{display:inline-flex;align-items:flex-end;justify-content:center;gap:2px;width:16px;height:14px;color:var(--primary)}.playing-indicator i{display:block;width:3px;height:12px;background:currentColor;transform-origin:bottom;animation:listening-tick 800ms steps(3,end) infinite}.playing-indicator i:nth-child(2){animation-delay:-270ms;height:14px}.playing-indicator i:nth-child(3){animation-delay:-530ms;height:10px}@keyframes listening-tick{0%,100%{transform:scaleY(.4)}50%{transform:scaleY(1)}}@media(prefers-reduced-motion:reduce){.playing-indicator i{animation:none;transform:scaleY(.65)}}
</style>
