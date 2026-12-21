import { computed, inject, ref, watch, type ComputedRef, type InjectionKey, type Ref } from 'vue'
import { applySkinVars, defaultSkinId, skinOf, skins, type SkinDef, type SkinId } from '../theme'

const STORAGE_KEY = 'nurqctl-skin'
const skinIds = new Set(skins.map((item) => item.id))

function asSkinId(value: string | null | undefined): SkinId {
  return value && skinIds.has(value as SkinId) ? (value as SkinId) : defaultSkinId
}

function readStored(): SkinId {
  try {
    return asSkinId(localStorage.getItem(STORAGE_KEY))
  } catch {
    return defaultSkinId
  }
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
  const skinId = ref<SkinId>(readStored())
  const skin = computed(() => skinOf(skinId.value))

  watch(
    skin,
    (value) => {
      applySkinVars(value)
      try {
        localStorage.setItem(STORAGE_KEY, value.id)
      } catch {
        // ignore quota / private mode
      }
    },
    { immediate: true },
  )

  function setSkin(id: SkinId) {
    skinId.value = asSkinId(id)
  }

  return {
    skinId,
    skin,
    skins,
    setSkin,
  }
}
