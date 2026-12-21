import { readdirSync, rmSync } from 'node:fs'
import { join } from 'node:path'

import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig } from 'vite'
import dts from 'vite-plugin-dts'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../../vite-chrome108.mjs'

const DIST = join(import.meta.dirname, 'dist')

function pruneMaps(): void {
  for (const name of readdirSync(DIST)) {
    if (name.endsWith('.map')) rmSync(join(DIST, name), { force: true })
  }
}

export default mergeConfig(
  chrome108ViteConfig,
  defineConfig({
    plugins: [
      vue(),
      dts({
        include: ['src/**/*.ts', 'src/**/*.vue'],
        insertTypesEntry: true,
        afterBuild() {
          pruneMaps()
        },
      }),
    ],
    build: {
      lib: {
        entry: 'src/index.ts',
        name: 'SheetCeGui',
        formats: ['es'],
        fileName: 'index',
        cssFileName: 'sheet-ce-gui',
      },
      sourcemap: false,
      cssCodeSplit: false,
      minify: true,
      rollupOptions: {
        external: ['vue', '@sheet/core', '@hufe921/canvas-editor', 'naive-ui'],
      },
    },
    css: {
      devSourcemap: false,
    },
  }),
)
