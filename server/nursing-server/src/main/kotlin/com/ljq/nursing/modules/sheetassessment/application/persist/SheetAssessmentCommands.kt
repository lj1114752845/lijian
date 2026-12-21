package com.ljq.nursing.modules.sheetassessment.application.persist

import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentChildRecordRequest
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import java.math.BigDecimal
import java.time.Instant

internal enum class PersistMode {
	DRAFT,
	ARCHIVE,
}

internal data class PersistCommand(
	val id: String?,
	val mode: PersistMode,
	val sheetCode: String?,
	val patientId: String?,
	val cureNo: String?,
	val visitId: String?,
	val score: BigDecimal?,
	val recordTime: Instant?,
	val details: Map<String, SheetAssessmentDetailCellVo>,
	/** false：归档时可沿用库内明细/快照（仅提交 id） */
	val detailsProvided: Boolean,
	/** true：更新时把 details 当补丁合并；新建插入忽略此标志 */
	val detailsMerge: Boolean = false,
	val signerId: String?,
	val signerName: String?,
	val nurseTaskId: String? = null,
	val bloodBagId: String? = null,
	val bloodAction: String? = null,
	val bloodProofs: List<BedsideProof>? = null,
	val bloodRemark: String? = null,
	/** TableSheet 子行；与父单同事务 */
	val subSheets: Map<String, List<SheetAssessmentChildRecordRequest>>? = null,
)

internal data class UpsertOneCommand(
	val id: String?,
	val existing: SheetAssessmentJdbcRepository.RecordRow?,
	val mode: PersistMode,
	val sheetCode: String,
	val patientId: String,
	val cureNo: String,
	val visitId: String?,
	val score: BigDecimal?,
	val recordTime: Instant?,
	val details: Map<String, SheetAssessmentDetailCellVo>,
	val detailsProvided: Boolean,
	val detailsMerge: Boolean,
	val signerId: String?,
	val signerName: String?,
	val fireSideEffects: Boolean,
	val nurseTaskId: String?,
)
