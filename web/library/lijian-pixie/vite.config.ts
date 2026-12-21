import { resolve } from 'node:path'
import { defineConfig, mergeConfig, type Plugin } from 'vite'
import dts from 'vite-plugin-dts'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../vite-chrome108.mjs'

/**
 * Vite lib 模式常把 ?url 资源打成 data:；改写为相对 dist 的文件路径并确保文件落盘。
 * 宿主（Vite）再 import 本包时，会跟随这些相对 URL 把资源打进宿主产物。
 */
function libAssetFiles(): Plugin {
  return {
    name: 'lijian-pixie-lib-assets',
    enforce: 'pre',
    async load(id) {
      const q = id.indexOf('?')
      if (q < 0) return null
      const query = id.slice(q + 1)
      if (!query.split('&').includes('url')) return null
      const file = id.slice(0, q)
      if (!/\.(png|mp3|wav)$/i.test(file)) return null
      const name = file.split(/[/\\]/).pop()!
      this.addWatchFile(file)
      const ref = this.emitFile({
        type: 'asset',
        name: `assets/${name}`,
        source: await (await import('node:fs/promises')).readFile(file),
      })
      return `export default import.meta.ROLLUP_FILE_URL_${ref};`
    },
  }
}

/** lib 模式 CSS 抽到单独文件后，JS 默认不 import；补上以免宿主只引 JS 时样式丢失、角色爆大 */
function injectCssImport(): Plugin {
  return {
    name: 'lijian-pixie-inject-css',
    enforce: 'post',
    async writeBundle(outputOpts) {
      const { readFile, writeFile } = await import('node:fs/promises')
      const { join } = await import('node:path')
      const dir = outputOpts.dir ?? resolve(__dirname, 'dist')
      const jsPath = join(dir, 'index.js')
      const cssFile = 'pixie.css'
      let code = await readFile(jsPath, 'utf8')
      if (code.includes(cssFile)) return
      code = `import './${cssFile}';\n${code}`
      await writeFile(jsPath, code, 'utf8')
    },
  }
}

export default mergeConfig(
  chrome108ViteConfig,
  defineConfig({
    plugins: [
      libAssetFiles(),
      injectCssImport(),
      dts({
        include: ['src'],
        rollupTypes: true,
        insertTypesEntry: true,
      }),
    ],
    build: {
      lib: {
        entry: resolve(__dirname, 'src/index.ts'),
        name: 'LijianPixie',
        formats: ['es'],
        fileName: () => 'index.js',
      },
      cssCodeSplit: false,
      assetsInlineLimit: 0,
      rollupOptions: {
        output: {
          assetFileNames: (info) => {
            const name = info.name ?? ''
            if (name.endsWith('.css')) return 'pixie.css'
            if (name.includes('assets/')) return name
            return 'assets/[name][extname]'
          },
        },
      },
      emptyOutDir: true,
    },
  }),
)
