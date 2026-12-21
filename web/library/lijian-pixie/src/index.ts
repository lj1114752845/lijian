import './style.css'
import { WhaleWidget } from './WhaleWidget'
import type { MountWhaleOptions, WhaleHandle } from './types'

export type {
  AnchorH,
  AnchorV,
  BubblePage,
  CharacterClickHandler,
  CharacterClickPayload,
  MountWhaleOptions,
  OpenBubbleOptions,
  WhaleEventHandlers,
  WhaleEvents,
  WhaleHandle,
  WhaleSettings,
} from './types'
export {
  BUBBLE_MIN_SCALE_LEVEL,
  DEFAULT_BUBBLE_DURATION_MS,
  SCALE_BASE_PX,
  SCALE_LEVEL_DEFAULT,
  SCALE_LEVEL_MAX,
  SCALE_LEVEL_MIN,
  SCALE_STEP,
  VOLUME_LEVEL_DEFAULT,
  VOLUME_LEVEL_MAX,
  VOLUME_LEVEL_MIN,
  sizePxFromLevel,
  volumeFromLevel,
} from './types'
export { DEFAULT_CLICK_MESSAGES } from './clickMessages'
export { WhaleWidget } from './WhaleWidget'

/** 在宿主容器挂载 Pixie 挂件 */
export function mountWhale(host: HTMLElement, options?: MountWhaleOptions): WhaleHandle {
  return new WhaleWidget(host, options)
}
