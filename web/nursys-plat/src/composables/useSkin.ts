import { computed, inject, watch, type ComputedRef, type InjectionKey, type Ref } from 'vue'
import { useLocalStorage } from '@vueuse/core'
import { applySkinVars, defaultSkinId, skinOf, skins, type SkinDef, type SkinId } from '../theme'

const skinIds = new Set(skins.map((item) => item.id))

function asSkinId(value: string): SkinId {
  return skinIds.has(value as SkinId) ? (value as SkinId) : defaultSkinId
}

export interface SkinState {
  skinId: Ref<SkinId>
  skin: ComputedRef<SkinDef>
  skins: SkinDef[]
  setSkin: (id: SkinId) => void
}

export const skinKey: InjectionKey<SkinState> = Symbol('skin')

export function injectSkin() {
  const state = inject(skinKey)
  if (!state) {
    throw new Error('缺少皮肤配置')
  }
  return state
}

export function useSkin(): SkinState {
  const stored = useLocalStorage('nursing-skin', defaultSkinId)
  const skinId = computed({
    get: () => asSkinId(stored.value),
    set: (id: SkinId) => {
      stored.value = id
    },
  })
  const skin = computed(() => skinOf(skinId.value))

  watch(
    skin,
    (value) => {
      applySkinVars(value)
    },
    { immediate: true },
  )

  function setSkin(id: SkinId) {
    skinId.value = id
  }

  return {
    skinId,
    skin,
    skins,
    setSkin,
  }
}
