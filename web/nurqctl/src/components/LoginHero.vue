<template>
  <svg class="hero" viewBox="0 0 640 480" role="img" aria-label="护理质控：检查、指标与闭环">
    <defs>
      <linearGradient id="qc-head" x1="0" y1="0" x2="1" y2="0">
        <stop offset="0" stop-color="#3bb8ee" />
        <stop offset="1" stop-color="#128fc9" />
      </linearGradient>
      <linearGradient id="qc-board" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#ffffff" />
        <stop offset="1" stop-color="#f3f9fc" />
      </linearGradient>
      <linearGradient id="qc-score" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0" stop-color="#18a8e8" />
        <stop offset="1" stop-color="#12b886" />
      </linearGradient>
      <filter id="qc-float" x="-20%" y="-20%" width="140%" height="140%">
        <feDropShadow dx="0" dy="12" stdDeviation="12" flood-color="#79b4d4" flood-opacity="0.22" />
      </filter>
      <filter id="qc-soft">
        <feGaussianBlur stdDeviation="1.4" />
      </filter>
    </defs>

    <ellipse cx="300" cy="450" rx="200" ry="14" fill="#18a8e8" opacity="0.1" />

    <!-- 质控检查板 -->
    <g class="board" filter="url(#qc-float)">
      <rect x="72" y="36" width="300" height="380" rx="18" fill="url(#qc-board)" stroke="#d5e7f2" />
      <rect x="72" y="36" width="300" height="54" rx="18" fill="url(#qc-head)" />
      <rect x="72" y="70" width="300" height="20" fill="url(#qc-head)" />
      <!-- 夹子 -->
      <rect x="188" y="22" width="68" height="22" rx="6" fill="#0e8fc4" />
      <rect x="200" y="28" width="44" height="10" rx="3" fill="#7fd0f0" opacity="0.7" />

      <rect filter="url(#qc-soft)" x="96" y="54" width="120" height="14" rx="7" fill="#fff" opacity="0.85" />
      <rect filter="url(#qc-soft)" x="300" y="56" width="48" height="10" rx="5" fill="#fff" opacity="0.4" />

      <text class="caption" x="96" y="118" fill="#64748b">病区质控检查</text>
      <rect x="96" y="128" width="252" height="1.5" fill="#e4eef4" />

      <g class="item i1">
        <rect class="box" x="96" y="148" width="22" height="22" rx="5" />
        <path class="tick" d="M101 159 l5 5 11-12" />
        <rect filter="url(#qc-soft)" class="label" x="132" y="153" width="160" height="12" rx="6" />
        <rect class="badge ok" x="300" y="150" width="44" height="18" rx="9" />
      </g>
      <g class="item i2">
        <rect class="box" x="96" y="196" width="22" height="22" rx="5" />
        <path class="tick" d="M101 207 l5 5 11-12" />
        <rect filter="url(#qc-soft)" class="label" x="132" y="201" width="148" height="12" rx="6" />
        <rect class="badge ok" x="300" y="198" width="44" height="18" rx="9" />
      </g>
      <g class="item i3">
        <rect class="box" x="96" y="244" width="22" height="22" rx="5" />
        <path class="tick" d="M101 255 l5 5 11-12" />
        <rect filter="url(#qc-soft)" class="label" x="132" y="249" width="172" height="12" rx="6" />
        <rect class="badge warn" x="300" y="246" width="44" height="18" rx="9" />
      </g>
      <g class="item i4">
        <rect class="box" x="96" y="292" width="22" height="22" rx="5" />
        <path class="tick" d="M101 303 l5 5 11-12" />
        <rect filter="url(#qc-soft)" class="label" x="132" y="297" width="136" height="12" rx="6" />
        <rect class="badge ok" x="300" y="294" width="44" height="18" rx="9" />
      </g>

      <!-- 整改条 -->
      <rect x="96" y="340" width="252" height="1.5" fill="#e4eef4" />
      <text class="caption" x="96" y="368" fill="#64748b">整改闭环</text>
      <rect class="pipeline" x="96" y="380" width="252" height="10" rx="5" fill="#e8f1f6" />
      <rect class="pipeline-fill" x="96" y="380" width="252" height="10" rx="5" fill="url(#qc-score)" />
    </g>

    <!-- 质量得分环 -->
    <g class="score-card" filter="url(#qc-float)">
      <rect x="400" y="56" width="200" height="210" rx="18" fill="#fff" stroke="#dceaf2" />
      <rect filter="url(#qc-soft)" x="424" y="78" width="88" height="12" rx="6" fill="#c5d6e2" />
      <circle cx="500" cy="168" r="58" fill="#f4fafd" stroke="#e2eef5" stroke-width="10" />
      <circle
        class="score-ring"
        cx="500"
        cy="168"
        r="58"
        fill="none"
        stroke="url(#qc-score)"
        stroke-width="10"
        stroke-linecap="round"
        transform="rotate(-90 500 168)"
      />
      <text class="score-num" x="500" y="162" text-anchor="middle" fill="#128fc9">96</text>
      <text class="score-unit" x="500" y="186" text-anchor="middle" fill="#8a99a6">质量分</text>
    </g>

    <!-- 指标柱 -->
    <g class="bars-card" filter="url(#qc-float)">
      <rect x="400" y="284" width="200" height="132" rx="16" fill="#fff" stroke="#dceaf2" />
      <rect filter="url(#qc-soft)" x="420" y="302" width="72" height="10" rx="5" fill="#c5d6e2" />
      <g class="bar b1" transform="translate(430 404)">
        <rect x="0" y="-64" width="22" height="64" rx="6" fill="#cfe6f4" />
        <rect class="bar-fill" x="0" y="-64" width="22" height="64" rx="6" fill="#18a8e8" />
      </g>
      <g class="bar b2" transform="translate(470 404)">
        <rect x="0" y="-48" width="22" height="48" rx="6" fill="#cfe6f4" />
        <rect class="bar-fill" x="0" y="-48" width="22" height="48" rx="6" fill="#3bb8ee" />
      </g>
      <g class="bar b3" transform="translate(510 404)">
        <rect x="0" y="-76" width="22" height="76" rx="6" fill="#cfe6f4" />
        <rect class="bar-fill" x="0" y="-76" width="22" height="76" rx="6" fill="#12b886" />
      </g>
      <g class="bar b4" transform="translate(550 404)">
        <rect x="0" y="-40" width="22" height="40" rx="6" fill="#cfe6f4" />
        <rect class="bar-fill" x="0" y="-40" width="22" height="40" rx="6" fill="#e89a1a" />
      </g>
    </g>

    <!-- PDCA 环：浮在检查板与右侧卡片之间，不挡整改条 -->
    <g class="pdca" filter="url(#qc-float)">
      <circle cx="348" cy="248" r="44" fill="#fff" stroke="#d5e7f2" />
      <g class="pdca-spin">
        <path d="M348 212 A36 36 0 0 1 382 236" fill="none" stroke="#18a8e8" stroke-width="7.5" stroke-linecap="round" />
        <path d="M384 244 A36 36 0 0 1 356 282" fill="none" stroke="#12b886" stroke-width="7.5" stroke-linecap="round" />
        <path d="M346 284 A36 36 0 0 1 312 256" fill="none" stroke="#e89a1a" stroke-width="7.5" stroke-linecap="round" />
        <path d="M312 248 A36 36 0 0 1 340 214" fill="none" stroke="#7c6cf0" stroke-width="7.5" stroke-linecap="round" />
      </g>
      <text class="pdca-label" x="348" y="252" text-anchor="middle" fill="#128fc9">PDCA</text>
    </g>

  </svg>
</template>

<style scoped src="./LoginHero.css"></style>
