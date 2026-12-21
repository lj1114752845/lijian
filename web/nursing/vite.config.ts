import { fileURLToPath, URL } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig } from 'vite'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../vite-chrome108.mjs'

/** Rollup 默认会把 `\0plugin-vue:…` 收成 `_plugin-vue_…`；去掉前导 `_`，避免部分静态托管 404 */
const INVALID_CHAR_REGEX = /[\0-\x1F\x7F<>*#"{}|^[\]`;?:&=+$,]/g
const DRIVE_LETTER_REGEX = /^[a-z]:/i
function sanitizeFileName(name: string) {
  const driveLetter = DRIVE_LETTER_REGEX.exec(name)?.[0] || ''
  return driveLetter + name.substring(driveLetter.length).replace(INVALID_CHAR_REGEX, '_').replace(/^_+/, '')
}

export default defineConfig(({ command }) =>
  mergeConfig(chrome108ViteConfig, {
    // 生产挂 /nursing/（history 深链）；开发仍用根路径便于本地打开
    base: command === 'serve' ? '/' : '/nursing/',
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    build: {
      outDir: 'nursing',
      sourcemap: false,
      rollupOptions: {
        output: { sanitizeFileName },
      },
    },
    css: {
      devSourcemap: false,
    },
    environments: {
      client: {
        build: { sourcemap: false },
        dev: { sourcemap: false },
      },
    },
    server: {
      port: 5173,
      host: true,
      watch: {
        ignored: ['**/nursing-server/**'],
      },
      proxy: {
        '/api': {
          target: 'http://localhost:8080',
          changeOrigin: true,
        },
        '/uploads': {
          target: 'http://localhost:8080',
          changeOrigin: true,
        },
      },
    },
    optimizeDeps: {
      exclude: [
        // 保留 import.meta.url → assets/*，避免预构建后资源 404
        '@lijian/pixie',
      ],
    },
  }),
)
