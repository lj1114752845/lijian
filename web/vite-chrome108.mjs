/**
 * Web 宿主 / 库 Vite 共用：Chromium 108 基线（dev + build）。
 * 见 `.rule/20-前端.md`。mobile-embed 勿引用本文件。
 */
export const CHROME108 = 'chrome108'

/** @type {import('vite').UserConfig} */
export const chrome108ViteConfig = {
  build: {
    target: CHROME108,
  },
  optimizeDeps: {
    rolldownOptions: {
      transform: {
        target: CHROME108,
      },
    },
  },
}
