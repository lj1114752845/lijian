<template>
  <svg class="hero" viewBox="0 0 640 460" role="img" aria-label="护理大屏示意">
    <defs>
      <linearGradient id="panel-bg" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#ffffff" />
        <stop offset="1" stop-color="#f3f9fc" />
      </linearGradient>
      <linearGradient id="panel-head" x1="0" y1="0" x2="1" y2="0">
        <stop offset="0" stop-color="#3bb8ee" />
        <stop offset="1" stop-color="#128fc9" />
      </linearGradient>
      <linearGradient id="panel-bed" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#e8f6fc" />
        <stop offset="1" stop-color="#d5eef8" />
      </linearGradient>
      <filter id="panel-float" x="-12%" y="-12%" width="124%" height="124%">
        <feDropShadow dx="0" dy="14" stdDeviation="14" flood-color="#79b4d4" flood-opacity="0.2" />
      </filter>
      <filter id="panel-soft">
        <feGaussianBlur stdDeviation="1.2" />
      </filter>
      <clipPath id="panel-clip">
        <rect x="72" y="44" width="496" height="340" rx="16" />
      </clipPath>
    </defs>

    <ellipse cx="320" cy="432" rx="190" ry="14" fill="#18a8e8" opacity="0.1" />

    <g filter="url(#panel-float)">
      <!-- 轻描边屏感：浅灰边框 + 圆角，不抢戏 -->
      <rect x="64" y="36" width="512" height="356" rx="22" fill="#e4eef4" />
      <rect x="72" y="44" width="496" height="340" rx="16" fill="url(#panel-bg)" />

      <g clip-path="url(#panel-clip)">
        <rect x="72" y="44" width="496" height="44" fill="url(#panel-head)" />
        <rect filter="url(#panel-soft)" x="96" y="58" width="120" height="14" rx="7" fill="#fff" opacity="0.85" />
        <rect filter="url(#panel-soft)" x="470" y="60" width="68" height="10" rx="5" fill="#fff" opacity="0.4" />

        <g class="beds">
          <g class="bed b1" transform="translate(96 108)">
            <rect width="108" height="78" rx="10" fill="url(#panel-bed)" stroke="#b8d9ea" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="30" height="14" rx="4" fill="#18a8e8" opacity="0.9" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="56" height="10" rx="4" fill="#9bb8c8" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="40" height="8" rx="4" fill="#c5d6e2" />
          </g>
          <g class="bed b2" transform="translate(220 108)">
            <rect width="108" height="78" rx="10" fill="url(#panel-bed)" stroke="#b8d9ea" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="30" height="14" rx="4" fill="#18a8e8" opacity="0.9" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="50" height="10" rx="4" fill="#9bb8c8" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="44" height="8" rx="4" fill="#c5d6e2" />
          </g>
          <g class="bed b3" transform="translate(344 108)">
            <rect width="108" height="78" rx="10" fill="#fde8e8" stroke="#e8b4b4" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="30" height="14" rx="4" fill="#e85a5a" opacity="0.92" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="52" height="10" rx="4" fill="#c49a9a" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="36" height="8" rx="4" fill="#dfc0c0" />
          </g>
          <g class="bed b4" transform="translate(468 108)">
            <rect width="80" height="78" rx="10" fill="url(#panel-bed)" stroke="#b8d9ea" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="28" height="14" rx="4" fill="#18a8e8" opacity="0.9" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="44" height="10" rx="4" fill="#9bb8c8" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="32" height="8" rx="4" fill="#c5d6e2" />
          </g>
          <g class="bed b5" transform="translate(96 202)">
            <rect width="108" height="78" rx="10" fill="url(#panel-bed)" stroke="#b8d9ea" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="30" height="14" rx="4" fill="#18a8e8" opacity="0.9" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="54" height="10" rx="4" fill="#9bb8c8" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="38" height="8" rx="4" fill="#c5d6e2" />
          </g>
          <g class="bed b6" transform="translate(220 202)">
            <rect width="108" height="78" rx="10" fill="url(#panel-bed)" stroke="#b8d9ea" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="30" height="14" rx="4" fill="#18a8e8" opacity="0.9" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="48" height="10" rx="4" fill="#9bb8c8" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="42" height="8" rx="4" fill="#c5d6e2" />
          </g>
          <g class="bed b7" transform="translate(344 202)">
            <rect width="108" height="78" rx="10" fill="url(#panel-bed)" stroke="#b8d9ea" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="30" height="14" rx="4" fill="#18a8e8" opacity="0.9" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="58" height="10" rx="4" fill="#9bb8c8" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="34" height="8" rx="4" fill="#c5d6e2" />
          </g>
          <g class="bed b8" transform="translate(468 202)">
            <rect width="80" height="78" rx="10" fill="#fff7ed" stroke="#e8c9a0" />
            <rect filter="url(#panel-soft)" x="12" y="12" width="28" height="14" rx="4" fill="#f59a23" opacity="0.9" />
            <rect filter="url(#panel-soft)" x="12" y="36" width="44" height="10" rx="4" fill="#c4a882" />
            <rect filter="url(#panel-soft)" x="12" y="54" width="30" height="8" rx="4" fill="#dfd0b8" />
          </g>
        </g>

        <rect x="72" y="300" width="496" height="84" fill="#eef5f9" />
        <rect x="72" y="300" width="496" height="1" fill="#d5e7f2" />
        <rect class="marquee" filter="url(#panel-soft)" x="96" y="324" width="180" height="12" rx="6" fill="#a8c4d4" />
        <rect filter="url(#panel-soft)" x="420" y="322" width="28" height="16" rx="8" fill="#c5d6e2" />
        <rect filter="url(#panel-soft)" x="456" y="322" width="28" height="16" rx="8" fill="#18a8e8" opacity="0.55" />
        <rect filter="url(#panel-soft)" x="492" y="322" width="28" height="16" rx="8" fill="#c5d6e2" />
      </g>
    </g>
  </svg>
</template>

<style scoped>
.hero {
  width: min(620px, 54vw);
  max-width: 100%;
  height: auto;
  display: block;
}

.bed {
  opacity: 0;
  animation: fadeIn 7.5s ease-in-out infinite;
}

.b1 {
  animation-delay: 0.15s;
}
.b2 {
  animation-delay: 0.4s;
}
.b3 {
  animation-delay: 0.65s;
}
.b4 {
  animation-delay: 0.9s;
}
.b5 {
  animation-delay: 1.15s;
}
.b6 {
  animation-delay: 1.4s;
}
.b7 {
  animation-delay: 1.65s;
}
.b8 {
  animation-delay: 1.9s;
}

.marquee {
  animation: marquee 7.5s ease-in-out infinite 2.2s;
  transform-box: fill-box;
  transform-origin: left center;
}

@keyframes fadeIn {
  0%,
  8% {
    opacity: 0;
  }
  18%,
  78% {
    opacity: 1;
  }
  90%,
  100% {
    opacity: 0.2;
  }
}

@keyframes marquee {
  0%,
  18% {
    transform: translateX(0);
    opacity: 0.45;
  }
  50% {
    transform: translateX(140px);
    opacity: 1;
  }
  82%,
  100% {
    transform: translateX(220px);
    opacity: 0.25;
  }
}

@media (prefers-reduced-motion: reduce) {
  .bed,
  .marquee {
    animation: none;
  }
  .bed {
    opacity: 1;
  }
}
</style>
