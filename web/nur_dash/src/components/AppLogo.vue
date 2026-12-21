<script setup lang="ts">
defineProps<{
  /** 院方 Logo URL；空则用内置 SVG */
  src?: string | null
}>()
</script>

<template>
  <img v-if="src" class="mark img" :src="src" alt="" />
  <svg v-else class="mark" viewBox="0 0 40 40" aria-hidden="true">
    <defs>
      <linearGradient id="dash-logo" x1="6" y1="2" x2="36" y2="38" gradientUnits="userSpaceOnUse">
        <stop offset="0" stop-color="var(--brand)" />
        <stop offset="1" stop-color="var(--brand-strong)" />
      </linearGradient>
    </defs>
    <rect width="40" height="40" rx="11" fill="url(#dash-logo)" />
    <rect
      x="8.6"
      y="10.2"
      width="22.8"
      height="15.6"
      rx="2.6"
      fill="none"
      stroke="#fff"
      stroke-width="2.4"
    />
    <path
      d="M11.8 19.6h3l1.3-2.9 1.9 5.8 2-7.2 1.6 4.3h6.6"
      fill="none"
      stroke="#fff"
      stroke-linecap="round"
      stroke-linejoin="round"
      stroke-width="2.1"
    />
    <path
      d="M20 25.8v3.2M15.6 30.4h8.8"
      fill="none"
      stroke="#fff"
      stroke-linecap="round"
      stroke-width="2.4"
    />
  </svg>
</template>

<style scoped>
.mark {
  width: var(--logo-mark, 40px);
  height: var(--logo-mark, 40px);
  min-width: var(--logo-mark, 40px);
  display: block;
  flex-shrink: 0;
  filter: drop-shadow(0 4px 8px rgba(var(--brand-rgb), 0.28));
}

.mark.img {
  object-fit: contain;
  border-radius: 8px;
  filter: none;
}
</style>
