/** 头像：超过此大小提示用户，并由前端压缩后再上传 */
export const AVATAR_COMPRESS_OVER_BYTES = 2 * 1024 * 1024
/** 头像原始文件上限，避免解码占满内存 */
export const AVATAR_MAX_PICK_BYTES = 10 * 1024 * 1024
/**
 * 落库 base64 目标体积：头像展示很小，压到约 300KB，
 * 避免 localStorage / 登录响应过大。
 */
const AVATAR_TARGET_BYTES = 300 * 1024
const MAX_EDGE = 960

function loadImage(file: Blob): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file)
    const img = new Image()
    img.onload = () => {
      URL.revokeObjectURL(url)
      resolve(img)
    }
    img.onerror = () => {
      URL.revokeObjectURL(url)
      reject(new Error('图片无法读取'))
    }
    img.src = url
  })
}

function canvasToBlob(canvas: HTMLCanvasElement, quality: number): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (blob) => {
        if (!blob) reject(new Error('压缩失败'))
        else resolve(blob)
      },
      'image/jpeg',
      quality,
    )
  })
}

function drawScaled(img: HTMLImageElement, maxEdge: number): HTMLCanvasElement {
  const scale = Math.min(1, maxEdge / Math.max(img.width, img.height))
  const w = Math.max(1, Math.round(img.width * scale))
  const h = Math.max(1, Math.round(img.height * scale))
  const canvas = document.createElement('canvas')
  canvas.width = w
  canvas.height = h
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('压缩失败')
  ctx.fillStyle = '#fff'
  ctx.fillRect(0, 0, w, h)
  ctx.drawImage(img, 0, 0, w, h)
  return canvas
}

/** 将图片压到约 300KB 的 JPEG，再以 base64 入库。 */
export async function compressImageForAvatar(file: File): Promise<File> {
  const img = await loadImage(file)
  let maxEdge = MAX_EDGE
  let quality = 0.85

  for (let attempt = 0; attempt < 10; attempt++) {
    const canvas = drawScaled(img, maxEdge)
    const blob = await canvasToBlob(canvas, quality)
    if (blob.size <= AVATAR_TARGET_BYTES) {
      return new File([blob], renameJpeg(file.name), { type: 'image/jpeg' })
    }
    if (quality > 0.45) {
      quality -= 0.1
    } else {
      maxEdge = Math.floor(maxEdge * 0.75)
      quality = 0.8
    }
  }

  const canvas = drawScaled(img, 480)
  const blob = await canvasToBlob(canvas, 0.65)
  if (blob.size > AVATAR_COMPRESS_OVER_BYTES) {
    throw new Error('压缩后仍过大，请换一张较小的图片')
  }
  return new File([blob], renameJpeg(file.name), { type: 'image/jpeg' })
}

/** 超过约 300KB 则压缩（含超过 2MB 的场景）；否则原样返回 */
export async function prepareAvatarFile(file: File): Promise<{ file: File; compressed: boolean }> {
  if (file.size <= AVATAR_TARGET_BYTES) {
    return { file, compressed: false }
  }
  const next = await compressImageForAvatar(file)
  return { file: next, compressed: true }
}

function renameJpeg(name: string): string {
  const base = name.replace(/\.[^.]+$/, '') || 'avatar'
  return `${base}.jpg`
}
