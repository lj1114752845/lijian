<template>
  <svg class="hero" viewBox="0 0 640 480" role="img" aria-label="护理文书填写示意">
    <defs>
      <linearGradient id="hero-head" x1="0" y1="0" x2="1" y2="0">
        <stop offset="0" stop-color="#3bb8ee" />
        <stop offset="1" stop-color="#128fc9" />
      </linearGradient>
      <linearGradient id="hero-paper" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#ffffff" />
        <stop offset="1" stop-color="#f4fafd" />
      </linearGradient>
      <filter id="hero-float" x="-18%" y="-18%" width="136%" height="136%">
        <feDropShadow dx="0" dy="14" stdDeviation="14" flood-color="#79b4d4" flood-opacity="0.2" />
      </filter>
      <filter id="hero-soft">
        <feGaussianBlur stdDeviation="1.6" />
      </filter>
    </defs>

    <ellipse cx="300" cy="448" rx="190" ry="16" fill="#18a8e8" opacity="0.1" />

    <g filter="url(#hero-float)">
      <rect x="86" y="28" width="340" height="400" rx="18" fill="url(#hero-paper)" stroke="#d5e7f2" />
      <rect x="86" y="28" width="340" height="58" rx="18" fill="url(#hero-head)" />
      <rect x="86" y="66" width="340" height="20" fill="url(#hero-head)" />
      <rect filter="url(#hero-soft)" x="118" y="50" width="132" height="16" rx="8" fill="#fff" opacity="0.78" />
      <rect filter="url(#hero-soft)" x="338" y="52" width="48" height="12" rx="6" fill="#fff" opacity="0.45" />

      <g filter="url(#hero-soft)">
        <rect x="118" y="108" width="88" height="10" rx="5" fill="#c5d6e2" />
        <rect x="214" y="108" width="148" height="10" rx="5" fill="#d7e4ec" />
      </g>
      <rect x="118" y="130" width="276" height="1.5" fill="#e4eef4" />

      <g class="row r1">
        <rect filter="url(#hero-soft)" class="bar" x="118" y="152" width="168" height="12" rx="6" />
        <rect class="box" x="372" y="148" width="20" height="20" rx="4" />
        <path class="tick" d="M376 158 l5 5 10-11" />
      </g>
      <g class="row r2">
        <rect filter="url(#hero-soft)" class="bar" x="118" y="192" width="196" height="12" rx="6" />
        <rect class="box" x="372" y="188" width="20" height="20" rx="4" />
        <path class="tick" d="M376 198 l5 5 10-11" />
      </g>
      <g class="row r3">
        <rect filter="url(#hero-soft)" class="bar" x="118" y="232" width="152" height="12" rx="6" />
        <rect class="box" x="372" y="228" width="20" height="20" rx="4" />
        <path class="tick" d="M376 238 l5 5 10-11" />
      </g>
      <g class="row r4">
        <rect filter="url(#hero-soft)" class="bar" x="118" y="272" width="112" height="12" rx="6" />
        <rect filter="url(#hero-soft)" class="fill" x="242" y="268" width="150" height="20" rx="8" />
      </g>
      <g class="row r5">
        <rect filter="url(#hero-soft)" class="bar" x="118" y="312" width="96" height="12" rx="6" />
        <rect filter="url(#hero-soft)" class="fill short" x="242" y="308" width="88" height="20" rx="8" />
      </g>

      <rect x="118" y="344" width="276" height="1.5" fill="#e4eef4" />
      <path class="sign" d="M128 386c28-22 36 14 56-10 16-18 28 8 44-6 12-10 22 4 36 8" />
      <rect class="cursor" x="118" y="148" width="3" height="20" rx="1.5" />
    </g>

    <g class="float-card" filter="url(#hero-float)">
      <rect x="448" y="96" width="168" height="196" rx="18" fill="#ffffff" stroke="#dceaf2" />
      <rect filter="url(#hero-soft)" x="468" y="118" width="72" height="12" rx="6" fill="#c5d6e2" />
      <rect filter="url(#hero-soft)" x="468" y="142" width="108" height="16" rx="8" fill="#d0dde6" />
      <g class="note n1">
        <circle cx="476" cy="186" r="3.5" fill="#18a8e8" />
        <rect filter="url(#hero-soft)" x="488" y="180" width="100" height="10" rx="5" fill="#cddbe4" />
      </g>
      <g class="note n2">
        <circle cx="476" cy="218" r="3.5" fill="#18a8e8" />
        <rect filter="url(#hero-soft)" x="488" y="212" width="88" height="10" rx="5" fill="#cddbe4" />
      </g>
      <g class="note n3">
        <circle cx="476" cy="250" r="3.5" fill="#e89a1a" />
        <rect filter="url(#hero-soft)" x="488" y="244" width="96" height="10" rx="5" fill="#e6d7b8" />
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

.bar {
  fill: #c5d6e2;
}

.box {
  fill: #fff;
  stroke: #c5d8e4;
  stroke-width: 1.5;
}

.tick {
  fill: none;
  stroke: #12b886;
  stroke-width: 2.4;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-dasharray: 22;
  stroke-dashoffset: 22;
}

.fill {
  fill: #cfe6f4;
  transform-box: fill-box;
  transform-origin: left center;
  transform: scaleX(0);
}

.sign {
  fill: none;
  stroke: #94a3b0;
  stroke-width: 2.4;
  stroke-linecap: round;
  stroke-dasharray: 180;
  stroke-dashoffset: 180;
}

.cursor {
  fill: var(--brand, #18a8e8);
}

.row.r1 .tick {
  animation: tick 9s ease-in-out infinite;
}
.row.r2 .tick {
  animation: tick 9s ease-in-out infinite 0.85s;
}
.row.r3 .tick {
  animation: tick 9s ease-in-out infinite 1.7s;
}
.row.r4 .fill {
  animation: grow 9s ease-in-out infinite 2.4s;
}
.row.r5 .fill {
  animation: grow 9s ease-in-out infinite 3s;
}
.sign {
  animation: sign 9s ease-in-out infinite;
}
.cursor {
  animation: caret 9s ease-in-out infinite;
}
.note.n1 {
  animation: appear 9s ease-in-out infinite 3.4s;
}
.note.n2 {
  animation: appear 9s ease-in-out infinite 4s;
}
.note.n3 {
  animation: appear 9s ease-in-out infinite 4.6s;
}
.float-card {
  animation: floaty 6s ease-in-out infinite;
}
.note {
  opacity: 0;
}

@keyframes tick {
  0%,
  8% {
    stroke-dashoffset: 22;
  }
  16%,
  82% {
    stroke-dashoffset: 0;
  }
  90%,
  100% {
    stroke-dashoffset: 22;
  }
}

@keyframes grow {
  0%,
  18% {
    transform: scaleX(0);
  }
  28%,
  82% {
    transform: scaleX(1);
  }
  92%,
  100% {
    transform: scaleX(0);
  }
}

@keyframes appear {
  0%,
  18% {
    opacity: 0;
  }
  26%,
  82% {
    opacity: 1;
  }
  90%,
  100% {
    opacity: 0;
  }
}

@keyframes sign {
  0%,
  38% {
    stroke-dashoffset: 180;
  }
  55%,
  82% {
    stroke-dashoffset: 0;
  }
  92%,
  100% {
    stroke-dashoffset: 180;
  }
}

@keyframes caret {
  0%,
  10% {
    transform: translate(0, 0);
    opacity: 1;
  }
  22% {
    transform: translate(0, 40px);
    opacity: 1;
  }
  34% {
    transform: translate(0, 80px);
    opacity: 1;
  }
  46% {
    transform: translate(124px, 120px);
    opacity: 1;
  }
  58% {
    transform: translate(10px, 226px);
    opacity: 0.25;
  }
  72%,
  100% {
    transform: translate(0, 0);
    opacity: 0;
  }
}

@keyframes floaty {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-7px);
  }
}

@media (prefers-reduced-motion: reduce) {
  .tick,
  .fill,
  .sign,
  .cursor,
  .note,
  .float-card {
    animation: none;
  }
  .tick {
    stroke-dashoffset: 0;
  }
  .fill {
    transform: scaleX(1);
  }
  .sign {
    stroke-dashoffset: 0;
  }
  .note {
    opacity: 1;
  }
  .cursor {
    opacity: 0;
  }
}
</style>
