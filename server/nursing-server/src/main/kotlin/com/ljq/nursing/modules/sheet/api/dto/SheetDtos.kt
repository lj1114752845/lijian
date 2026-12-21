package com.ljq.nursing.modules.sheet.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.math.BigDecimal
import java.time.Instant

/* ---------------- 文书模板 ---------------- */

/** 文书维护列表：一码一行。 */
data class SheetSummaryVo(
	val code: String,
	val name: String,
	val category: String?,
	/** 元数据 SHEET_CATEGORY.name；无对照时为 null */
	val categoryName: String? = null,
	val enabled: Int,
	val sortOrder: Int,
	val tags: String?,
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class CreateSheetRequest(
	@field:NotBlank(message = "请输入文书编码")
	@field:Size(max = 64, message = "文书编码过长")
	val code: String = "",
	@field:NotBlank(message = "请输入文书名称")
	@field:Size(max = 200, message = "文书名称过长")
	val name: String = "",
	@field:Size(max = 64, message = "分类过长")
	val category: String? = null,
	val sortOrder: Int = 0,
	@field:Size(max = 500, message = "标签过长")
	val tags: String? = null,
	/** 1=护理记录页可见并可查询 */
	val recordVisible: Int = 0,
	/** 1=评估目录与评估历史不可见 */
	val assessHidden: Int = 0,
	val extProperties: String? = null,
)

data class UpdateSheetRequest(
	@field:NotBlank(message = "请输入文书名称")
	@field:Size(max = 200, message = "文书名称过长")
	val name: String = "",
	@field:Size(max = 64, message = "分类过长")
	val category: String? = null,
	val sortOrder: Int = 0,
	@field:Size(max = 500, message = "标签过长")
	val tags: String? = null,
	/** 1=护理记录页可见并可查询 */
	val recordVisible: Int = 0,
	/** 1=评估目录与评估历史不可见 */
	val assessHidden: Int = 0,
	val extProperties: String? = null,
)

data class UpdateSheetStatusRequest(
	val enabled: Int = 1,
)

data class UpdateSheetCeDocumentRequest(
	/** CE getValue().data 的 JSON 文本；空串清空 */
	val ceDocument: String? = null,
)

data class UpdateSheetRecordCeDocumentRequest(
	/** 记录预览 CE getValue().data 的 JSON 文本；空串清空 */
	val recordCeDocument: String? = null,
)

/* ---------------- 字段 ---------------- */

data class SheetItemVo(
	val sheetCode: String,
	val code: String,
	val caption: String,
	val controlType: String,
	val sortOrder: Int,
	val groupName: String?,
	val mappingCode: String?,
	val optionSourceScript: String?,
	val preloadScript: String?,
	val triggerFields: String?,
	val uiExpr: String?,
	val dataExpr: String?,
	val onClickScript: String?,
	val extProperties: String?,
	val optionCount: Int,
	/** 是否允许维护静态选项（控件类型支持且无动态脚本） */
	val staticOptionsAllowed: Boolean,
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class UpsertSheetItemRequest(
	@field:NotBlank(message = "请输入字段编码")
	@field:Size(max = 64, message = "字段编码过长")
	val code: String = "",
	@field:NotBlank(message = "请输入字段标题")
	@field:Size(max = 200, message = "字段标题过长")
	val caption: String = "",
	@field:NotBlank(message = "请选择控件类型")
	@field:Size(max = 32, message = "控件类型过长")
	val controlType: String = "Text",
	val sortOrder: Int = 0,
	@field:Size(max = 100, message = "分组名过长")
	val groupName: String? = null,
	/** 可选业务映射码（列保留；抽数走 EXTRACT / Item.<项码>） */
	@field:Size(max = 64, message = "映射代码过长")
	val mappingCode: String? = null,
	val optionSourceScript: String? = null,
	val preloadScript: String? = null,
	@field:Size(max = 500, message = "依赖字段过长")
	val triggerFields: String? = null,
	val uiExpr: String? = null,
	val dataExpr: String? = null,
	val onClickScript: String? = null,
	val extProperties: String? = null,
)

/* ---------------- 选项 ---------------- */

data class SheetItemOptionVo(
	val id: Long,
	val sheetCode: String,
	val itemCode: String,
	val value: String,
	val text: String,
	val parent: String?,
	val sortOrder: Int,
	val isDefault: Int,
	val weightedScore: BigDecimal,
	val allowAdditional: Int,
	val extProperties: String?,
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class UpsertSheetItemOptionRequest(
	@field:NotBlank(message = "请输入选项编码")
	@field:Size(max = 128, message = "选项编码过长")
	val value: String = "",
	@field:NotBlank(message = "请输入选项名称")
	@field:Size(max = 200, message = "选项名称过长")
	val text: String = "",
	@field:Size(max = 128, message = "父节点过长")
	val parent: String? = null,
	val sortOrder: Int = 0,
	val isDefault: Int = 0,
	val weightedScore: BigDecimal = BigDecimal.ZERO,
	val allowAdditional: Int = 0,
	val extProperties: String? = null,
)

/** 登录即可的文书下拉：启用模板。 */
data class SheetLookupVo(
	val code: String,
	val name: String,
	val category: String?,
)

/** 当前护士个人常用文书（目录顶部「常用」；含使用次数）。 */
data class SheetFrequentVo(
	val code: String,
	val name: String,
	val category: String?,
	val useCount: Int,
)
