import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig } from 'vite'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../../vite-chrome108.mjs'

const root = dirname(fileURLToPath(import.meta.url))

export default mergeConfig(
  chrome108ViteConfig,
  defineConfig({
    plugins: [vue()],
    resolve: {
      alias: {
        // 开发直连源码，改 bridge/gui/core 即时生效
        '@sheet/ce-gui': resolve(root, '../ce-gui/src/index.ts'),
        '@sheet/core': resolve(root, '../core/src/index.ts'),
      },
    },
    server: {
      port: 5179,
      open: true,
    },
    build: {
      sourcemap: false,
    },
    css: {
      devSourcemap: false,
    },
  }),
)
