import legacy from '@vitejs/plugin-legacy'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

/**
 * 移动 WebView 嵌入页。
 * - base './'：随 App 本地静态服务相对路径加载
 * - legacy：尽量覆盖 Chrome 51+（Vue3 需原生 Proxy，约 ≥49；目标与 App minChromeMajor=51 对齐）
 * - 禁止 sourcemap（仓库 web-frontend 规则）
 */
export default defineConfig({
  base: './',
  plugins: [
    vue(),
    legacy({
      targets: ['chrome >= 51'],
      modernPolyfills: true,
    }),
  ],
  build: {
    sourcemap: false,
    cssCodeSplit: false,
    target: 'es2015',
  },
  css: {
    devSourcemap: false,
  },
  server: {
    port: 5176,
    proxy: {
      '/api': { target: 'http://localhost:8080', changeOrigin: true },
      '/uploads': { target: 'http://localhost:8080', changeOrigin: true },
    },
  },
})
