<template>
  <div class="backdrop" aria-hidden="true">
    <span class="orb orb-a" />
    <span class="orb orb-b" />
    <span class="orb orb-c" />

    <svg class="ecg" viewBox="0 0 1440 220" preserveAspectRatio="none">
      <path class="ecg-ghost" :d="wave" />
      <path class="ecg-line" :d="wave" />
    </svg>

    <svg class="marks" viewBox="0 0 1440 900" preserveAspectRatio="xMidYMid slice">
      <g class="plus plus-a" transform="translate(180 220)">
        <path d="M0-14h0M-10 0h20M0-10v20" />
      </g>
      <g class="plus plus-b" transform="translate(1180 160)">
        <path d="M0-14h0M-10 0h20M0-10v20" />
      </g>
      <g class="plus plus-c" transform="translate(1080 620)">
        <path d="M0-14h0M-10 0h20M0-10v20" />
      </g>
      <g class="heart" transform="translate(260 680)">
        <path
          d="M0 10c-8-10-22-2-22 10 0 14 22 24 22 24s22-10 22-24c0-12-14-20-22-10Z"
        />
      </g>
    </svg>
  </div>
</template>

<script setup lang="ts">
const beat =
  'h48 l6-2 8-28 8 56 8-42 6 16 6 0 h56 l6-2 8-24 8 48 8-36 6 14 6 0'
const wave = `M-40 118 ${beat} ${beat} ${beat} ${beat} ${beat} ${beat} ${beat} ${beat}`
</script>

<style scoped>
.backdrop {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  z-index: 0;
}

.orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(8px);
  animation: drift 16s ease-in-out infinite;
}

.orb-a {
  width: 420px;
  height: 420px;
  left: -120px;
  top: -80px;
  background: radial-gradient(circle, rgba(var(--brand-rgb), 0.22), transparent 70%);
}

.orb-b {
  width: 360px;
  height: 360px;
  right: -80px;
  top: 18%;
  background: radial-gradient(circle, rgba(var(--brand-rgb), 0.16), transparent 68%);
  animation-duration: 20s;
  animation-delay: -4s;
}

.orb-c {
  width: 480px;
  height: 280px;
  left: 18%;
  bottom: -90px;
  background: radial-gradient(circle, rgba(var(--brand-rgb), 0.12), transparent 70%);
  animation-duration: 22s;
  animation-delay: -8s;
}

.ecg {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 8%;
  width: 100%;
  height: 180px;
  opacity: 0.55;
}

.ecg-ghost,
.ecg-line {
  fill: none;
  stroke-linejoin: round;
  stroke-linecap: round;
}

.ecg-ghost {
  stroke: rgba(var(--brand-rgb), 0.18);
  stroke-width: 3;
}

.ecg-line {
  stroke: var(--brand);
  stroke-width: 2.2;
  stroke-dasharray: 220 980;
  animation: scan 5.2s linear infinite;
}

.marks {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}

.plus path {
  fill: none;
  stroke: var(--mix-brand-45-white);
  stroke-width: 3.5;
  stroke-linecap: round;
}

.plus {
  opacity: 0.35;
  transform-box: fill-box;
  transform-origin: center;
  animation: pulse 4.8s ease-in-out infinite;
}

.plus-b {
  animation-delay: -1.6s;
}

.plus-c {
  animation-delay: -3s;
}

.heart path {
  fill: rgba(var(--brand-rgb), 0.28);
  stroke: var(--mix-brand-50-white);
  stroke-width: 1.4;
}

.heart {
  opacity: 0.4;
  transform-box: fill-box;
  transform-origin: center;
  animation: beat 1.6s ease-in-out infinite;
}

@keyframes scan {
  to {
    stroke-dashoffset: -1200;
  }
}

@keyframes drift {
  0%,
  100% {
    transform: translate(0, 0) scale(1);
  }
  50% {
    transform: translate(18px, -14px) scale(1.06);
  }
}

@keyframes pulse {
  0%,
  100% {
    opacity: 0.18;
    transform: scale(1);
  }
  50% {
    opacity: 0.5;
    transform: scale(1.12);
  }
}

@keyframes beat {
  0%,
  100% {
    transform: scale(1);
    opacity: 0.28;
  }
  18% {
    transform: scale(1.16);
    opacity: 0.5;
  }
  32% {
    transform: scale(0.96);
  }
  46% {
    transform: scale(1.1);
  }
}

@media (prefers-reduced-motion: reduce) {
  .orb,
  .ecg-line,
  .plus,
  .heart {
    animation: none;
  }
}
</style>
