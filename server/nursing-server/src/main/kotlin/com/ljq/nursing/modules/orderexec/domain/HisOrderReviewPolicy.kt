package com.ljq.nursing.modules.orderexec.domain

import java.time.Instant

/**
 * HIS 医嘱入站后，护理审态怎么变。
 *
 * - 退回(REJECTED)后再收到开立/变更：一律重开待审（医生已处理退回）
 * - 已通过(APPROVED)且关键临床字段变了：重开待审并标「待重审」
 * - 作废/停止：不重开审口（本身也不能审）
 * - 内容未变的已通过：保持原审态
 */
object HisOrderReviewPolicy {

	data class Existing(
		val reviewStatus: String,
		val reviewChanged: Boolean,
		val reviewPriorItem: String?,
		val reviewTime: Instant?,
		val reviewerId: String?,
		val reviewerName: String?,
		val reviewRemark: String?,
		val reviewOutboundRequestId: String?,
		val itemCode: String?,
		val itemName: String?,
		val dose: String?,
		val doseUnit: String?,
		val freqCode: String?,
		val routeCode: String?,
		val orderControl: String?,
		val startTimeKey: String?,
		val stopTimeKey: String?,
		val skinTestRequired: Boolean?,
	)

	data class Incoming(
		val itemCode: String?,
		val itemName: String?,
		val dose: String?,
		val doseUnit: String?,
		val freqCode: String?,
		val routeCode: String?,
		val orderControl: String?,
		val startTimeKey: String?,
		val stopTimeKey: String?,
		val skinTestRequired: Boolean?,
		val orderStatus: String?,
	)

	data class Decision(
		val reviewStatus: String,
		val reviewChanged: Boolean,
		val reviewPriorItem: String?,
		/** 重开待审时清掉上一轮审核人/备注/出站键 */
		val clearReviewMeta: Boolean,
	)

	fun decide(existing: Existing?, incoming: Incoming): Decision {
		if (existing == null) {
			return Decision(
				reviewStatus = OrderReviewStatuses.PENDING,
				reviewChanged = false,
				reviewPriorItem = null,
				clearReviewMeta = true,
			)
		}
		if (HisOrderStatuses.blocksNurseReview(incoming.orderStatus)) {
			return Decision(
				reviewStatus = existing.reviewStatus,
				reviewChanged = existing.reviewChanged,
				reviewPriorItem = existing.reviewPriorItem,
				clearReviewMeta = false,
			)
		}

		val contentChanged = clinicalContentChanged(existing, incoming)
		val status = OrderReviewStatuses.normalize(existing.reviewStatus) ?: OrderReviewStatuses.PENDING

		return when (status) {
			OrderReviewStatuses.REJECTED -> Decision(
				reviewStatus = OrderReviewStatuses.PENDING,
				reviewChanged = true,
				reviewPriorItem = priorLabel(existing, contentChanged),
				clearReviewMeta = true,
			)
			OrderReviewStatuses.APPROVED -> {
				if (!contentChanged) {
					Decision(
						reviewStatus = OrderReviewStatuses.APPROVED,
						reviewChanged = existing.reviewChanged,
						reviewPriorItem = existing.reviewPriorItem,
						clearReviewMeta = false,
					)
				} else {
					Decision(
						reviewStatus = OrderReviewStatuses.PENDING,
						reviewChanged = true,
						reviewPriorItem = existing.itemName?.trim()?.take(200)?.ifBlank { null },
						clearReviewMeta = true,
					)
				}
			}
			else -> Decision(
				reviewStatus = OrderReviewStatuses.PENDING,
				reviewChanged = existing.reviewChanged,
				reviewPriorItem = existing.reviewPriorItem,
				clearReviewMeta = false,
			)
		}
	}

	fun clinicalContentChanged(existing: Existing, incoming: Incoming): Boolean {
		fun n(s: String?) = s?.trim().orEmpty()
		return n(existing.itemCode) != n(incoming.itemCode) ||
			n(existing.itemName) != n(incoming.itemName) ||
			n(existing.dose) != n(incoming.dose) ||
			n(existing.doseUnit) != n(incoming.doseUnit) ||
			n(existing.freqCode) != n(incoming.freqCode) ||
			n(existing.routeCode) != n(incoming.routeCode) ||
			n(existing.orderControl) != n(incoming.orderControl) ||
			n(existing.startTimeKey) != n(incoming.startTimeKey) ||
			n(existing.stopTimeKey) != n(incoming.stopTimeKey) ||
			existing.skinTestRequired != incoming.skinTestRequired
	}

	private fun priorLabel(existing: Existing, contentChanged: Boolean): String? {
		if (!contentChanged) {
			return existing.reviewPriorItem ?: existing.itemName?.trim()?.take(200)?.ifBlank { null }
		}
		return existing.itemName?.trim()?.take(200)?.ifBlank { null } ?: existing.reviewPriorItem
	}
}
