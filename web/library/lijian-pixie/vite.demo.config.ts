import { resolve } from 'node:path'
import { defineConfig, mergeConfig } from 'vite'
// @ts-expect-error shared chrome108 fragment outside package
import { chrome108ViteConfig } from '../../vite-chrome108.mjs'

// dev/demo 与 prod 同一 Chrome108 基线（审查规则 2.9，禁止两套口径）
export default mergeConfig(chrome108ViteConfig, defineConfig({
  root: resolve(__dirname, 'demo'),
  publicDir: resolve(__dirname, 'assets'),
  server: {
    host: '127.0.0.1',
    port: 5174,
  },
  preview: {
    host: '127.0.0.1',
    port: 5174,
  },
  resolve: {
    // 精确匹配（$ 锚定），避免 '@lijian/pixie' 前缀吞掉 '@lijian/pixie/style.css'
    alias: [
      { find: /^@lijian\/pixie\/style\.css$/, replacement: resolve(__dirname, 'src/style.css') },
      { find: /^@lijian\/pixie$/, replacement: resolve(__dirname, 'src/index.ts') },
    ],
  },
}))
