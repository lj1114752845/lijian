package com.ljq.nursing.modules.care.application.trigger

import com.ljq.nursing.modules.care.application.CareEventTypes
import com.ljq.nursing.modules.care.application.CareSourceTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import java.math.BigDecimal
import java.time.Instant

/**
 * 触发源数据（规则脚本根键 `Data` 的唯一来源）。
 *
 * 四型各自承载**该源的全部业务数据**，形状随源而定：
 * - [Sheet]  整份文书记录（记录头 + 全部项明细 + 质控附加）
 * - [Task]   整条任务（全部列 + payload + 本次完成上下文）
 * - [HisInbound]  adapter 归一后的报文全量 + 落库派生字段
 * - [HisOutbound] 出站 body 全量 + HIS 应答
 *
 * 与病区/病人快照的区别：Patient / Visit 是**事件处理完成后**的库快照，属于环境；
 * 本模型是触发瞬间的源数据。脚本里除 `Data` 外的环境键见 [TriggerContextBuilder]。
 */
sealed interface TriggerSource {
	/** 事件类型（CareEventTypes.*）。 */
	val type: String

	/** 规则来源分类（CareSourceTypes.*，与 lmn_care_rule.source_type 一致）。 */
	val sourceType: String

	/** 规则 source_code（文书码 / TASK_COMPLETED / 事件码 / intent）。 */
	val sourceCode: String

	/** 事件主键（recordId / taskId / eventId / requestId）。 */
	val id: String

	/** 事件发生时间（不是求值时间；脚本判断超时/跨天用这个）。 */
	val at: Instant

	/** 文书归档。 */
	data class Sheet(
		val sheetCode: String,
		val sheetName: String?,
		val sheetCategory: String?,
		val recordId: String,
		/**
		 * 事件主键；缺省同 [recordId]。仅手动勾选措施（无文书记录）时由调用方给合成 id。
		 */
		val eventId: String = recordId,
		val score: BigDecimal?,
		val recordTime: Instant?,
		val submitTime: Instant?,
		val signTime: Instant?,
		val status: Int?,
		val signerId: String?,
		val signerName: String?,
		/** 项码 → 单元格（value / text / additionalText / score / mappingCode）。 */
		val details: Map<String, Map<String, Any?>>,
		/** 质控类文书附加（kind / sheetCode / recordId）；普通评估为空。 */
		val qc: Map<String, Any?>,
		override val at: Instant,
	) : TriggerSource {
		override val type: String get() = CareEventTypes.SHEET_ARCHIVED
		override val sourceType: String get() = CareSourceTypes.SHEET
		override val sourceCode: String get() = sheetCode
		override val id: String get() = eventId
	}

	/**
	 * 任务完成。[row] 必须是**完成之后**的任务行（status 已变 1、complete_time 已写），
	 * 否则规则看到的是待办状态。
	 */
	data class Task(
		val row: NurseTaskJdbcRepository.TaskRow,
		val completeAt: Instant,
		val completeBy: String?,
		val completeName: String?,
		/** 超时完成（status=7，或完成时间晚于 dueTime）。 */
		val overdue: Boolean,
		/** 本次完成提交的扫码证明（expect / value）。 */
		val proofs: List<Map<String, Any?>>,
		val evidenceKey: String?,
		val evidence: Map<String, Any?>,
	) : TriggerSource {
		override val type: String get() = CareEventTypes.TASK_COMPLETED
		override val sourceType: String get() = CareSourceTypes.TASK
		override val sourceCode: String get() = CareEventTypes.TASK_COMPLETED
		override val id: String get() = row.id
		override val at: Instant get() = completeAt
	}

	/**
	 * HIS 入站。[fields] = adapter 归一报文全量 **合并** SyncService 落库派生字段（派生覆盖同名）。
	 * [payloadJson] 供护理任务继承父 payload 使用，不在脚本上下文暴露。
	 */
	data class HisInbound(
		val eventCode: String,
		val eventId: String,
		val category: String,
		val fields: Map<String, Any?>,
		val payloadJson: String?,
		override val at: Instant,
	) : TriggerSource {
		override val type: String get() = CareEventTypes.HIS_INBOUND
		override val sourceType: String get() = CareSourceTypes.HIS
		override val sourceCode: String get() = eventCode
		override val id: String get() = eventId
	}

	/** HIS 出站成功。[body] 为出站请求体全量，[response] 为 HIS 应答。 */
	data class HisOutbound(
		val action: String,
		val requestId: String,
		val category: String,
		val body: Map<String, Any?>,
		val response: OutboundResponse,
		override val at: Instant,
	) : TriggerSource {
		override val type: String get() = CareEventTypes.HIS_OUTBOUND
		override val sourceType: String get() = CareSourceTypes.HIS_OUT
		override val sourceCode: String get() = action
		override val id: String get() = requestId
	}
}

/**
 * 出站结果（HIS 应答）。
 * [body] 能解析成 JSON 就给对象，否则给原文；[raw] 永远保留原始响应串。
 */
data class OutboundResponse(
	val status: String,
	val httpStatus: Int?,
	val body: Any?,
	val raw: String?,
	val vendorPath: String?,
	val errorMsg: String?,
)
