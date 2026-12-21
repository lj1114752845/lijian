package com.ljq.nursing.modules.vital.api.dto

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

enum class VitalGroupKind {
	SLOT,
	BP,
	DAY,
}

/** 时点体征：一次写入多项 item（含血压，同一 groupId）。 */
data class CreateVitalRequest(
	val cureNo: String = "",
	val recordTime: Instant? = null,
	/** 录入模式（元数据 VITAL_ENTRY_MODE）：ROUTINE|FREE|H24；空则取启用项第一个 */
	val entryMode: String? = null,
	val temperature: BigDecimal? = null,
	val temperature2: BigDecimal? = null,
	val tempRoute: String? = null,
	val slotStatus: String? = null,
	val pulse: Int? = null,
	val respiration: Int? = null,
	val heartRate: Int? = null,
	val painScore: BigDecimal? = null,
	val painScoreAfter: BigDecimal? = null,
	val sbp: Int? = null,
	val dbp: Int? = null,
	val remark: String? = null,
	/** 扩充体征（kind=EXTRA）；按配置 code 写入，不进体温单图。 */
	val extras: List<VitalDayValueDto> = emptyList(),
)

/** 体征时点保存后的聚合快照。 */
data class VitalSignVo(
	val id: String,
	val visitId: Long,
	val cureNo: String,
	val patientId: String,
	val recordTime: Instant,
	val groupId: String? = null,
	val temperature: BigDecimal? = null,
	val temperature2: BigDecimal? = null,
	val tempRoute: String? = null,
	val slotStatus: String? = null,
	val pulse: Int? = null,
	val respiration: Int? = null,
	val heartRate: Int? = null,
	val sbp: Int? = null,
	val dbp: Int? = null,
	val painScore: BigDecimal? = null,
	val painScoreAfter: BigDecimal? = null,
	val remark: String? = null,
	val createName: String? = null,
	/** 本批次扩充项快照 */
	val extras: List<VitalDayValueDto> = emptyList(),
)

/** 日项目一条值：按配置 code 写入 EAV。 */
data class VitalDayValueDto(
	val code: String = "",
	val value: String? = null,
	/** 附属值（如体重备注） */
	val value1: String? = null,
)

data class UpsertVitalDayRequest(
	val cureNo: String = "",
	val recordDate: LocalDate? = null,
	val values: List<VitalDayValueDto> = emptyList(),
)

data class VitalDayVo(
	val id: String,
	val cureNo: String,
	val recordDate: String,
	val groupId: String? = null,
	val values: List<VitalDayValueDto> = emptyList(),
)

/** 同档历史组（录入侧栏历史；含回填快照字段）。 */
data class VitalGroupVo(
	val groupId: String,
	val kind: VitalGroupKind,
	val recordTime: Instant,
	val createTime: Instant?,
	val createName: String?,
	val summary: String,
	val latest: Boolean = false,
	/** SLOT/BP：归桶时点；DAY 为空。日级 SLOT 查询时用于回填选时。 */
	val hour: Int? = null,
	val temperature: BigDecimal? = null,
	val temperature2: BigDecimal? = null,
	val tempRoute: String? = null,
	val slotStatus: String? = null,
	val pulse: Int? = null,
	val respiration: Int? = null,
	val heartRate: Int? = null,
	val sbp: Int? = null,
	val dbp: Int? = null,
	val painScore: BigDecimal? = null,
	/** DAY：按配置 code；SLOT：扩充项 extras */
	val values: List<VitalDayValueDto> = emptyList(),
	/** SLOT 录入模式：ROUTINE|FREE|H24；老数据为空 */
	val entryMode: String? = null,
)

/** 体征录入模式字典（元数据 VITAL_ENTRY_MODE；按 sort_order 排序，首个为默认）。 */
data class VitalEntryModeVo(
	val code: String,
	val name: String,
)

data class TempSheetWeekVo(
	val header: TempSheetHeaderVo,
	val days: List<TempSheetDayVo>,
	val events: List<TempSheetEventVo>,
	val weekStart: String,
	/** 本次住院入院日（yyyy-MM-dd）；分页锚点 */
	val admitDate: String = "",
	/** 手术日（yyyy-MM-dd），取本就诊最早未取消手术任务计划日；手术日数据此推算 */
	val surgeryDate: String = "",
	/** 从入院日起的体温单页码，0=第1页 */
	val pageIndex: Int = 0,
	/** 可编辑滑动窗（小时），来自系统配置 VITAL/EDIT_WINDOW_HOURS */
	val editWindowHours: Int = 12,
	/** ISO-8601：早于此时刻的时点不可改 */
	val editNotBefore: String = "",
	/** 血压每日展示条数 = [bpHours] 长度（按区间取最新） */
	val bpTimesPerDay: Int = 2,
	/** 血压区间起点（小时）：[0,12) / [12,24) */
	val bpHours: List<Int> = listOf(0, 12),
	/** 录入模式（启用项，按 sort_order 排序；第一个为默认） */
	val entryModes: List<VitalEntryModeVo> = emptyList(),
)

data class TempSheetHeaderVo(
	val hospitalName: String = "",
	val title: String = "体温单",
	val patientName: String = "",
	val ageText: String = "",
	val gender: String = "",
	val wardName: String = "",
	val bedNo: String = "",
	val inpatientNo: String = "",
)

data class TempSheetDayVo(
	val date: String,
	val hospitalDay: Int? = null,
	/** 由手术计划日推算：手术当日=0，次日=1…；无手术则为空 */
	val postOpDay: Int? = null,
	/** 按配置 code；图表底栏按 chartKey 填下列槽位字段 */
	val values: List<VitalDayValueDto> = emptyList(),
	val stool: String? = null,
	val urineVolumeMl: BigDecimal? = null,
	val weightKg: BigDecimal? = null,
	val weightNote: String? = null,
	val heightCm: BigDecimal? = null,
	val intakeMl: BigDecimal? = null,
	val outputMl: BigDecimal? = null,
	val drainageMl: BigDecimal? = null,
	val allergyDrugs: String? = null,
	val slots: List<TempSheetSlotVo> = emptyList(),
	/** 日项目历史组数（≥2 时录入头提示） */
	val dayGroupCount: Int = 0,
	/** 血压底栏固定条数（区间按 record_time 取最新，空区间为 null 占位） */
	val bpReadings: List<VitalBpReadingVo> = emptyList(),
)

/** 血压区间最新值（底栏展示）。 */
data class VitalBpReadingVo(
	val sbp: Int? = null,
	val dbp: Int? = null,
	val recordedAt: String? = null,
)

data class TempSheetSlotVo(
	/** 格子标签（2/6/10/14/18/22，4 小时格中心） */
	val hour: Int,
	/** 该组真实记录时间（ISO-8601）；前端按此时间轴落点 */
	val recordedAt: String? = null,
	/** 组 id；同格多组时每组一行 */
	val groupId: String? = null,
	val status: String = "none",
	val temperature: BigDecimal? = null,
	val temperature2: BigDecimal? = null,
	val tempRoute: String? = null,
	val pulse: Int? = null,
	val respiration: Int? = null,
	val heartRate: Int? = null,
	val painScore: BigDecimal? = null,
	val painScoreAfter: BigDecimal? = null,
	val sbp: Int? = null,
	val dbp: Int? = null,
	/** 体征历史组数（含血压，同档） */
	val slotGroupCount: Int = 0,
	/** 该时点最新扩充项值，保存后回显用 */
	val extras: List<VitalDayValueDto> = emptyList(),
)

data class TempSheetEventVo(
	val date: String,
	val hour: Int,
	val text: String,
	/** 真实时间（ISO-8601）；前端按此时间轴落点 */
	val recordedAt: String? = null,
)

/** 日项目配置项（表 lmn_vital_day_item）。 */
data class VitalDayItemVo(
	val code: String,
	val name: String,
	/** HAND | IO_SHEET | ALLERGY */
	val source: String,
	val unit: String? = null,
	val sortOrder: Int = 0,
	/** NUMBER | TEXT | SUGGEST */
	val widget: String = "NUMBER",
	/** HALF | FULL */
	val span: String = "HALF",
	val enabled: Int = 1,
	val suggestOptions: List<String>? = null,
	/** 体温单底栏槽；空则不进标准底栏（过程/图用 chartKey 或 code） */
	val chartKey: String? = null,
	/** 可选保留键（列保留）；IO 主路径为 EXTRACT.IO_LINE，仅 IO_SHEET 可填 */
	val mapping: String? = null,
	/** NUMBER 下界；空=不校 */
	val valueMin: BigDecimal? = null,
	/** NUMBER 上界；空=不校 */
	val valueMax: BigDecimal? = null,
)

/** 布局维护：整表替换日项目配置。 */
data class SaveVitalDayItemsRequest(
	val items: List<SaveVitalDayItemRequest>,
)

data class SaveVitalDayItemRequest(
	val code: String,
	val name: String,
	val widget: String,
	val source: String,
	val unit: String? = null,
	val span: String = "HALF",
	val sortOrder: Int? = null,
	val enabled: Int = 1,
	val suggestOptions: List<String>? = null,
	val chartKey: String? = null,
	val mapping: String? = null,
	val valueMin: BigDecimal? = null,
	val valueMax: BigDecimal? = null,
)

/** 时点体征配置项（表 lmn_vital_sign_item）。 */
data class VitalSignItemVo(
	val code: String,
	val name: String,
	/** CHART | EXTRA */
	val kind: String,
	val unit: String? = null,
	val valueMin: BigDecimal? = null,
	val valueMax: BigDecimal? = null,
	val sortOrder: Int = 0,
	val enabled: Int = 1,
)

data class SaveVitalSignItemsRequest(
	val items: List<SaveVitalSignItemRequest>,
)

data class SaveVitalSignItemRequest(
	val code: String,
	val name: String,
	val kind: String,
	val unit: String? = null,
	val valueMin: BigDecimal? = null,
	val valueMax: BigDecimal? = null,
	val sortOrder: Int? = null,
	val enabled: Int = 1,
)

data class VitalAllergySuggestVo(
	val allergyDrugs: String,
)

/** 体温单保存记录（总表）：当前版快照 + CA 签名预留位。 */
data class VitalRecordVo(
	val id: String,
	val groupId: String,
	val recordKind: String,
	val recordTime: String,
	val recordDate: String? = null,
	val createName: String? = null,
	val createTime: String? = null,
	/** 仅详情接口返回原始快照。 */
	val itemsJson: String? = null,
	/** 第三方 CA 签名结果；未接入时为空。 */
	val caSignJson: String? = null,
	/** SLOT 录入模式：ROUTINE|FREE|H24；DAY 为空 */
	val entryMode: String? = null,
)

/** 从出入量文书按映射抽出的当日汇总；不落 lmn_vital_item。 */
data class VitalIoPullVo(
	val sheetCode: String,
	val date: String,
	/** EMPTY / LIST */
	val source: String,
	val intakeMl: BigDecimal? = null,
	val outputMl: BigDecimal? = null,
	val urineVolumeMl: BigDecimal? = null,
	val stool: String? = null,
	val drainageMl: BigDecimal? = null,
	val hint: String? = null,
)

/** 时间窗内一条出入量文书行：总入/总出/尿量/大便/引流。 */
data class VitalIoLineVo(
	val recordId: String,
	val sheetCode: String,
	val status: Int,
	val bizTime: Instant?,
	val createName: String? = null,
	val intakeMl: BigDecimal? = null,
	val outputMl: BigDecimal? = null,
	val urineMl: BigDecimal? = null,
	val stool: String? = null,
	val drainageMl: BigDecimal? = null,
	val defaultSelected: Boolean = true,
)

data class VitalIoListVo(
	val sheetCode: String,
	val from: String,
	val to: String,
	val lines: List<VitalIoLineVo> = emptyList(),
	val intakeMl: BigDecimal? = null,
	val outputMl: BigDecimal? = null,
	val urineVolumeMl: BigDecimal? = null,
	val stool: String? = null,
	val drainageMl: BigDecimal? = null,
)

