import { readdirSync, rmSync } from 'node:fs'
import { join } from 'node:path'

import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig } from 'vite'
import dts from 'vite-plugin-dts'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../../vite-chrome108.mjs'

const DIST = join(import.meta.dirname, 'dist')

function pruneDistDeclarations(): void {
  const keep = new Set(['index.js', 'index.d.ts', 'index.css'])
  for (const name of readdirSync(DIST)) {
    if (name.endsWith('.map') || !keep.has(name)) {
      rmSync(join(DIST, name), { recursive: true, force: true })
    }
  }
}

export default mergeConfig(
  chrome108ViteConfig,
  defineConfig({
    plugins: [
      vue(),
      dts({
        tsconfigPath: './tsconfig.build.json',
        // 不卷 @sheet/core：api-extractor 分析引擎源码会炸；类型保留对 @sheet/core 的引用即可
        bundleTypes: false,
        insertTypesEntry: true,
        afterBuild() {
          pruneDistDeclarations()
        },
      }),
    ],
    build: {
      lib: {
        entry: 'src/index.ts',
        formats: ['es'],
        fileName: 'index',
      },
      minify: true,
      sourcemap: false,
      rollupOptions: {
        external: ['vue', 'naive-ui', '@sheet/core'],
      },
    },
    css: {
      devSourcemap: false,
    },
  }),
)
