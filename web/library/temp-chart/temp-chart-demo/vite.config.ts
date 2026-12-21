import { fileURLToPath, URL } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig } from 'vite'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../../vite-chrome108.mjs'

export default mergeConfig(
  chrome108ViteConfig,
  defineConfig({
    plugins: [vue()],
    resolve: {
      alias: {
        '@lijian/temp-chart-core': fileURLToPath(
          new URL('../temp-chart-core/src/index.ts', import.meta.url),
        ),
        '@lijian/temp-chart-gui': fileURLToPath(
          new URL('../temp-chart-gui/src/index.ts', import.meta.url),
        ),
      },
    },
    server: { port: 5188 },
    build: { sourcemap: false },
  }),
)
