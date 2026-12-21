/**
 * 文书纸面渲染。
 *
 * 页眉由**每个文书的 CE 版式自带**（`ceDocument.header`，canvas-editor 原生区，每页重复），
 * 不再有全院公共页眉，也不再往正文 `main` 顶部拼装。
 *
 * 这里只做一件事：把版式里的 `{{ParamKey}}` 展开成业务值。
 * - 只在渲染/预览/打印路径调用，绝不写回 `ce_document`，更不进 `details_json`。
 * - 参数与引擎 `$Param` 同源（PascalCase），由宿主注入。
 */
import { fillPlaceholders } from '@sheet/core'

export function resolvePrintDocument(
  doc: unknown,
  params: Record<string, unknown>,
): unknown {
  return fillPlaceholders(doc ?? { main: [] }, params)
}
