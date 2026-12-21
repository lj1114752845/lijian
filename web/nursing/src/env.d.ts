/// <reference types="vite/client" />

export {}

declare module 'vue-router' {
  interface RouteMeta {
    public?: boolean
    title?: string
    permission?: string
    /** 任一满足即可进入 */
    permissions?: string[]
  }
}
