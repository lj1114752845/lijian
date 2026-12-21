import { readdirSync, rmSync } from 'node:fs'
import { join } from 'node:path'
import { defineConfig, mergeConfig } from 'vite'
import dts from 'vite-plugin-dts'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../../vite-chrome108.mjs'

const DIST = join(import.meta.dirname, 'dist')

function pruneDist(): void {
  for (const name of readdirSync(DIST)) {
    if (name.endsWith('.map')) {
      rmSync(join(DIST, name), { force: true })
      continue
    }
    if (name === 'index.js' || name === 'index.d.ts') continue
    rmSync(join(DIST, name), { recursive: true, force: true })
  }
}

export default mergeConfig(
  chrome108ViteConfig,
  defineConfig({
    plugins: [
      dts({
        tsconfigPath: './tsconfig.build.json',
        bundleTypes: true,
        insertTypesEntry: true,
        afterBuild() {
          pruneDist()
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
        external: ['konva', /^konva\//],
      },
    },
  }),
)
