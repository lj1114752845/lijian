import { defineConfig } from 'vitest/config'

// node 环境跑测试，同时证明 core 不依赖 DOM
export default defineConfig({
  test: {
    environment: 'node',
    include: ['tests/**/*.test.ts'],
  },
})
