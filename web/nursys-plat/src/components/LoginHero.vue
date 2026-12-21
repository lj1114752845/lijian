<template>
  <svg class="hero" viewBox="0 0 640 480" role="img" aria-label="系统平台：布局与配置维护示意">
    <defs>
      <linearGradient id="plat-head" x1="0" y1="0" x2="1" y2="0">
        <stop offset="0" stop-color="#3bb8ee" />
        <stop offset="1" stop-color="#128fc9" />
      </linearGradient>
      <linearGradient id="plat-panel" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#ffffff" />
        <stop offset="1" stop-color="#f3f9fc" />
      </linearGradient>
      <linearGradient id="plat-card" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#e8f6fc" />
        <stop offset="1" stop-color="#d5eef8" />
      </linearGradient>
      <filter id="plat-float" x="-18%" y="-18%" width="136%" height="136%">
        <feDropShadow dx="0" dy="12" stdDeviation="12" flood-color="#79b4d4" flood-opacity="0.22" />
      </filter>
      <filter id="plat-soft">
        <feGaussianBlur stdDeviation="1.4" />
      </filter>
    </defs>

    <ellipse cx="300" cy="448" rx="200" ry="14" fill="#18a8e8" opacity="0.1" />

    <!-- 床位卡布局画布 -->
    <g class="canvas" filter="url(#plat-float)">
      <rect x="64" y="40" width="340" height="380" rx="18" fill="url(#plat-panel)" stroke="#d5e7f2" />
      <rect x="64" y="40" width="340" height="52" rx="18" fill="url(#plat-head)" />
      <rect x="64" y="72" width="340" height="20" fill="url(#plat-head)" />
      <rect filter="url(#plat-soft)" x="88" y="56" width="120" height="14" rx="7" fill="#fff" opacity="0.85" />
      <rect filter="url(#plat-soft)" x="320" y="58" width="56" height="10" rx="5" fill="#fff" opacity="0.4" />

      <!-- 网格参考线 -->
      <g class="grid" opacity="0.35">
        <line x1="88" y1="120" x2="380" y2="120" stroke="#c5d6e2" stroke-width="1" stroke-dasharray="4 6" />
        <line x1="88" y1="220" x2="380" y2="220" stroke="#c5d6e2" stroke-width="1" stroke-dasharray="4 6" />
        <line x1="88" y1="320" x2="380" y2="320" stroke="#c5d6e2" stroke-width="1" stroke-dasharray="4 6" />
        <line x1="184" y1="108" x2="184" y2="390" stroke="#c5d6e2" stroke-width="1" stroke-dasharray="4 6" />
        <line x1="280" y1="108" x2="280" y2="390" stroke="#c5d6e2" stroke-width="1" stroke-dasharray="4 6" />
      </g>

      <!-- 床位卡落位 -->
      <g class="bed b1">
        <rect x="96" y="132" width="76" height="72" rx="10" fill="url(#plat-card)" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="106" y="144" width="36" height="8" rx="4" fill="#7eb8d4" />
        <rect filter="url(#plat-soft)" x="106" y="160" width="52" height="6" rx="3" fill="#a8c9da" />
        <rect filter="url(#plat-soft)" x="106" y="174" width="28" height="6" rx="3" fill="#a8c9da" />
        <circle cx="158" cy="148" r="6" fill="#18a8e8" opacity="0.55" />
      </g>
      <g class="bed b2">
        <rect x="192" y="132" width="76" height="72" rx="10" fill="url(#plat-card)" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="202" y="144" width="36" height="8" rx="4" fill="#7eb8d4" />
        <rect filter="url(#plat-soft)" x="202" y="160" width="52" height="6" rx="3" fill="#a8c9da" />
        <rect filter="url(#plat-soft)" x="202" y="174" width="28" height="6" rx="3" fill="#a8c9da" />
        <circle cx="254" cy="148" r="6" fill="#12b886" opacity="0.55" />
      </g>
      <g class="bed b3">
        <rect x="288" y="132" width="76" height="72" rx="10" fill="url(#plat-card)" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="298" y="144" width="36" height="8" rx="4" fill="#7eb8d4" />
        <rect filter="url(#plat-soft)" x="298" y="160" width="52" height="6" rx="3" fill="#a8c9da" />
        <rect filter="url(#plat-soft)" x="298" y="174" width="28" height="6" rx="3" fill="#a8c9da" />
        <circle cx="350" cy="148" r="6" fill="#e89a1a" opacity="0.55" />
      </g>
      <g class="bed b4">
        <rect x="96" y="232" width="76" height="72" rx="10" fill="url(#plat-card)" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="106" y="244" width="36" height="8" rx="4" fill="#7eb8d4" />
        <rect filter="url(#plat-soft)" x="106" y="260" width="52" height="6" rx="3" fill="#a8c9da" />
        <circle cx="158" cy="248" r="6" fill="#18a8e8" opacity="0.45" />
      </g>
      <g class="bed b5">
        <rect x="192" y="232" width="76" height="72" rx="10" fill="url(#plat-card)" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="202" y="244" width="36" height="8" rx="4" fill="#7eb8d4" />
        <rect filter="url(#plat-soft)" x="202" y="260" width="52" height="6" rx="3" fill="#a8c9da" />
        <circle cx="254" cy="248" r="6" fill="#12b886" opacity="0.45" />
      </g>
      <g class="bed b6 ghost">
        <rect
          x="288"
          y="232"
          width="76"
          height="72"
          rx="10"
          fill="none"
          stroke="#18a8e8"
          stroke-width="1.6"
          stroke-dasharray="6 5"
        />
      </g>

      <!-- 拖拽手柄光标 -->
      <g class="cursor">
        <rect x="300" y="250" width="52" height="48" rx="8" fill="#fff" stroke="#18a8e8" stroke-width="1.5" opacity="0.95" />
        <rect filter="url(#plat-soft)" x="308" y="258" width="28" height="6" rx="3" fill="#c5d6e2" />
        <rect filter="url(#plat-soft)" x="308" y="270" width="36" height="5" rx="2.5" fill="#d0dde6" />
        <circle cx="340" cy="262" r="4" fill="#18a8e8" />
      </g>

      <rect x="96" y="340" width="252" height="1.5" fill="#e4eef4" />
      <rect filter="url(#plat-soft)" class="save-bar" x="96" y="360" width="252" height="28" rx="10" fill="#18a8e8" />
      <rect filter="url(#plat-soft)" x="180" y="370" width="84" height="8" rx="4" fill="#fff" opacity="0.85" />
    </g>

    <!-- 配置侧卡 -->
    <g class="side" filter="url(#plat-float)">
      <rect x="432" y="72" width="176" height="280" rx="18" fill="#fff" stroke="#dceaf2" />
      <rect filter="url(#plat-soft)" x="452" y="94" width="80" height="12" rx="6" fill="#c5d6e2" />

      <g class="cfg c1">
        <rect filter="url(#plat-soft)" x="452" y="128" width="96" height="10" rx="5" fill="#cddbe4" />
        <rect class="toggle" x="560" y="124" width="28" height="16" rx="8" fill="#d7e4ec" />
        <circle class="knob" cx="568" cy="132" r="5.5" fill="#fff" />
      </g>
      <g class="cfg c2">
        <rect filter="url(#plat-soft)" x="452" y="168" width="88" height="10" rx="5" fill="#cddbe4" />
        <rect class="toggle on" x="560" y="164" width="28" height="16" rx="8" fill="#18a8e8" />
        <circle class="knob on" cx="580" cy="172" r="5.5" fill="#fff" />
      </g>
      <g class="cfg c3">
        <rect filter="url(#plat-soft)" x="452" y="208" width="104" height="10" rx="5" fill="#cddbe4" />
        <rect class="slider-track" x="452" y="236" width="136" height="8" rx="4" fill="#e8f1f6" />
        <rect class="slider-fill" x="452" y="236" width="136" height="8" rx="4" fill="#18a8e8" />
        <circle class="slider-thumb" cx="520" cy="240" r="8" fill="#fff" stroke="#18a8e8" stroke-width="2" />
      </g>

      <g class="mod m1">
        <rect x="452" y="272" width="40" height="40" rx="10" fill="#e8f6fc" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="460" y="286" width="24" height="6" rx="3" fill="#7eb8d4" />
      </g>
      <g class="mod m2">
        <rect x="500" y="272" width="40" height="40" rx="10" fill="#e8f6fc" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="508" y="286" width="24" height="6" rx="3" fill="#7eb8d4" />
      </g>
      <g class="mod m3">
        <rect x="548" y="272" width="40" height="40" rx="10" fill="#e8f6fc" stroke="#b8d7e8" />
        <rect filter="url(#plat-soft)" x="556" y="286" width="24" height="6" rx="3" fill="#7eb8d4" />
      </g>
    </g>

    <!-- 齿轮：布局与配置联动 -->
    <g class="gear" filter="url(#plat-float)" transform="translate(404 220)">
      <circle r="36" fill="#fff" stroke="#d5e7f2" />
      <g class="gear-spin">
        <path
          fill="#18a8e8"
          opacity="0.85"
          d="M0-22l4.2-2.4 2.4 4.2 4.8-.4 1.2 4.6 4.6 1.2-.4 4.8 4.2 2.4-2.4 4.2 2.4 4.2-4.2 2.4.4 4.8-4.6 1.2-1.2 4.6-4.8-.4-2.4 4.2-4.2-2.4-4.2 2.4-2.4-4.2-4.8.4-1.2-4.6-4.6-1.2.4-4.8-4.2-2.4 2.4-4.2-2.4-4.2 4.2-2.4-.4-4.8 4.6-1.2 1.2-4.6 4.8.4 2.4-4.2z"
        />
        <circle r="10" fill="#fff" />
        <circle r="5" fill="#128fc9" />
      </g>
    </g>
  </svg>
</template>

<style scoped src="./LoginHero.css"></style>
