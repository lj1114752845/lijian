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
      <linearGradient id="qc-logo" x1="6" y1="2" x2="36" y2="38" gradientUnits="userSpaceOnUse">
        <stop offset="0" stop-color="var(--brand)" />
        <stop offset="1" stop-color="var(--brand-strong)" />
      </linearGradient>
      <mask id="qc-check">
        <rect width="40" height="40" fill="#fff" />
        <path
          d="M14.2 19.4l3.7 3.7 7.6-7.9"
          fill="none"
          stroke="#000"
          stroke-linecap="round"
          stroke-linejoin="round"
          stroke-width="3.2"
        />
      </mask>
    </defs>
    <rect width="40" height="40" rx="11" fill="url(#qc-logo)" />
    <path
      fill="#fff"
      mask="url(#qc-check)"
      d="M20 4.8c3.9 2.5 7.8 3.8 11.7 4.3v8.2c0 7.7-4.7 12.8-11.7 16.2-7-3.4-11.7-8.5-11.7-16.2V9.1C12.2 8.6 16.1 7.3 20 4.8Z"
    />
  </svg>
</template>

<style scoped>
.mark {
  width: var(--logo-mark);
  height: var(--logo-mark);
  min-width: var(--logo-mark);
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
