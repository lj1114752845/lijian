<script setup lang="ts">
/**
 * 护理加载动画：输液滴注 GIF + 底部提示文字。
 * 仅封装展示组件，不含业务逻辑；页面按需引入。
 *
 * <NurseLoading text="正在加载床位卡…" />
 * <NurseLoading :size="96" text="正在加载体温单" />
 */
import dripUrl from '../assets/loading/nurse-drip.gif'

withDefaults(
  defineProps<{
    /** 动画边长（px），源图 120，建议 72~160 */
    size?: number
    /** 底部提示文字；传空串则不显示文字行 */
    text?: string
    /** 紧凑模式：去掉外层留白，供嵌入 NSpin 等插槽使用 */
    bare?: boolean
  }>(),
  {
    size: 120,
    text: '加载中…',
    bare: false,
  },
)
</script>

<template>
  <div class="nurse-loading" :class="{ 'nurse-loading--bare': bare }" role="status" aria-live="polite">
    <img
      class="nurse-loading__gif"
      :src="dripUrl"
      :style="{ width: `${size}px`, height: `${size}px` }"
      alt=""
    />
    <p v-if="text" class="nurse-loading__text">{{ text }}</p>
  </div>
</template>

<style scoped>
.nurse-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 16px 0;
}

.nurse-loading--bare {
  padding: 0;
  gap: 0;
}

.nurse-loading__gif {
  display: block;
  /* GIF 自带浅底，圆角裁掉方角 */
  border-radius: 12px;
}

.nurse-loading__text {
  margin: 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--color-text-muted);
  letter-spacing: 0.02em;
}
</style>
