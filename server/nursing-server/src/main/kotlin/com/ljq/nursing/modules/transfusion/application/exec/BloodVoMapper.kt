package com.ljq.nursing.modules.transfusion.application.exec

import com.ljq.nursing.modules.transfusion.api.dto.BloodBagVo
import com.ljq.nursing.modules.transfusion.api.dto.BloodFlowEntryVo
import com.ljq.nursing.modules.transfusion.api.dto.TransfusionVo
import com.ljq.nursing.modules.transfusion.application.BloodEventCodes
import com.ljq.nursing.modules.transfusion.application.BloodFlowConfigService
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import org.springframework.stereotype.Component

/** 输血执行 VO 映射：血袋/病例行转视图对象，供门面与控制器复用。 */
@Component
class BloodVoMapper(
	private val flow: BloodFlowConfigService,
	private val support: BloodStepSupport,
) {
	fun toBagVo(row: BloodBagJdbcRepository.BagRow): BloodBagVo {
		val nextAction = support.nextAction(row)
		val step = nextAction?.let { flow.stepByAction(BloodFlowConfigService.CATEGORY, row.flowVersion, it) }
		val secondCheck =
			if (nextAction == BloodEventCodes.START) {
				support.startRequiresSecondCheck(row)
			} else {
				step?.let { flow.secondCheck(it) } ?: false
			}
		val beforeComplete = support.beforeCompleteSteps(step, secondCheck)
		val entries = flow.entries(BloodFlowConfigService.CATEGORY, row.flowVersion)
			.filter { support.entryAvailable(it, row, nextAction) }
			.map { BloodFlowEntryVo(it.action, it.actionName, flow.sheetCode(it), it.sortNo) }
		return BloodBagVo(
			id = row.id,
			transfusionId = row.transfusionId,
			transfusionNo = row.transfusionNo,
			category = row.category,
			requestNo = row.requestNo,
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			bedNo = row.bedNo,
			patientName = row.patientName,
			sex = row.sex,
			ageText = row.ageText,
			transfusionStatus = row.transfusionStatus,
			productSummary = row.productSummary,
			totalVolume = row.totalVolume,
			transfusionStartedAt = row.transfusionStartedAt,
			transfusionEndedAt = row.transfusionEndedAt,
			bagNo = row.bagNo,
			donationCode = row.donationCode,
			issueNo = row.issueNo,
			outStoreNo = row.outStoreNo,
			productCode = row.productCode,
			productName = row.productName,
			abo = row.abo,
			rh = row.rh,
			volumeText = row.volumeText,
			expireAt = row.expireAt,
			crossmatchResult = row.crossmatchResult,
			receptorAbo = row.receptorAbo,
			receptorRh = row.receptorRh,
			status = row.status,
			stage = row.stage,
			currentAction = row.currentAction,
			issueTime = row.issueTime,
			receivedAt = row.receivedAt,
			startedAt = row.startedAt,
			endedAt = row.endedAt,
			returnedAt = row.returnedAt,
			nextAction = nextAction,
			nextActionType = step?.stepType,
			nextActionName = step?.actionName,
			reactionFlag = row.transfusionReactionFlag == 1,
			beforeComplete = beforeComplete,
			requireSecondCheck = secondCheck,
			receiveEnabled = support.receiveEnabled(row),
			// 任意 TOUR 动作都带配置时长（含新增的巡视节点），不再只认内置观察码。
			nextIntervalMinutes = if (step?.stepType.equals("TOUR", ignoreCase = true)) {
				flow.intervalMinutes(step)
			} else {
				null
			},
			nextSheetCode = if (step?.stepType.equals("RECORD", ignoreCase = true)) flow.sheetCode(step) else null,
			entries = entries,
			planTime = row.planTime,
		)
	}

	fun toVo(row: TransfusionJdbcRepository.TransfusionRow): TransfusionVo =
		TransfusionVo(
			id = row.id,
			transfusionNo = row.transfusionNo,
			requestNo = row.requestNo,
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			bedNo = row.bedNo,
			patientName = row.patientName,
			sex = row.sex,
			ageText = row.ageText,
			productSummary = row.productSummary,
			totalVolume = row.totalVolume,
			status = row.status,
			category = row.category,
			flowVersion = row.flowVersion,
			startedAt = row.startedAt,
			endedAt = row.endedAt,
			reactionFlag = row.reactionFlag == 1,
		)
}
