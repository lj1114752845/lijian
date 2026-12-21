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
      <linearGradient id="kj-logo" x1="6" y1="2" x2="36" y2="38" gradientUnits="userSpaceOnUse">
        <stop offset="0" stop-color="var(--brand)" />
        <stop offset="1" stop-color="var(--brand-strong)" />
      </linearGradient>
      <mask id="kj-pulse">
        <rect width="40" height="40" fill="#fff" />
        <path
          fill="none"
          stroke="#000"
          stroke-linecap="round"
          stroke-linejoin="round"
          stroke-width="2.2"
          d="M8 21.2h5.2l1.5-3.6 2.2 7.2 2.4-9.2 2 5.6H32"
        />
      </mask>
    </defs>
    <rect width="40" height="40" rx="11" fill="url(#kj-logo)" />
    <path
      fill="#fff"
      mask="url(#kj-pulse)"
      d="M20 32.6c-.4 0-.8-.15-1.1-.45C14.2 27.7 10.4 24.2 8.6 21.2 6.5 17.6 7.1 13.2 10.2 11c1.7-1.2 3.9-1.5 5.8-.7 1.1.5 2 1.3 2.7 2.3.1.2.4.2.6 0 .7-1 1.6-1.8 2.7-2.3 1.9-.8 4.1-.5 5.8.7 3.1 2.2 3.7 6.6 1.6 10.2-1.8 3-5.6 6.5-10.3 10.95-.3.3-.7.45-1.1.45Z"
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
