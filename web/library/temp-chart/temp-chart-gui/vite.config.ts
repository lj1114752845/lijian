import { fileURLToPath } from 'node:url'
import { defineConfig, mergeConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import dts from 'vite-plugin-dts'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../../vite-chrome108.mjs'

const rootDir = fileURLToPath(new URL('.', import.meta.url))

export default mergeConfig(
  chrome108ViteConfig,
  defineConfig({
    plugins: [
      vue(),
      dts({
        include: ['src'],
        insertTypesEntry: true,
      }),
    ],
    build: {
      lib: {
        entry: fileURLToPath(new URL('./src/index.ts', import.meta.url)),
        formats: ['es'],
        fileName: 'index',
      },
      sourcemap: false,
      cssCodeSplit: false,
      rollupOptions: {
        external: [
          'vue',
          'naive-ui',
          '@lijian/temp-chart-core',
          'konva',
          /^konva\//,
        ],
      },
    },
    // silence unused
    root: rootDir,
  }),
)
