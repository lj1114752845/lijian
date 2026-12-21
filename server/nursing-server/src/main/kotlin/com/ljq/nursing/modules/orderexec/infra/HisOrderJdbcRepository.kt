package com.ljq.nursing.modules.orderexec.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.orderexec.domain.OrderReviewStatuses
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class HisOrderJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	companion object {
		private val ORDER_COLS = """
			his_order_id, combo_id, combo_seq, recipe_id, recipe_seq, cure_no, order_class, order_status,
			item_code, item_name, dose, dose_unit, freq_code, freq_name, route_code, route_name,
			start_time, long_temp_flag, order_time, skin_test_required, skin_test_result,
			review_status, review_time, reviewer_id, reviewer_name, review_remark,
			review_outbound_request_id, review_changed, review_prior_item, patient_id, his_visit_id,
			apply_no, apply_status, apply_status_raw
		""".trimIndent()
	}

	data class OrderRow(
		val hisOrderId: String,
		val comboId: String?,
		val comboSeq: Int? = null,
		val recipeId: String? = null,
		val recipeSeq: String? = null,
		val cureNo: String,
		val orderClass: String,
		val orderStatus: String?,
		val itemCode: String?,
		val itemName: String?,
		val dose: String?,
		val doseUnit: String?,
		val freqCode: String?,
		val freqName: String?,
		val routeCode: String?,
		val routeName: String?,
		val startTime: Instant?,
		val longTempFlag: String? = null,
		val orderTime: Instant? = null,
		val skinTestRequired: Boolean,
		val skinTestResult: String?,
		val reviewStatus: String = OrderReviewStatuses.PENDING,
		val reviewTime: Instant? = null,
		val reviewerId: String? = null,
		val reviewerName: String? = null,
		val reviewRemark: String? = null,
		val reviewOutboundRequestId: String? = null,
		val reviewChanged: Boolean = false,
		val reviewPriorItem: String? = null,
		val patientId: String? = null,
		val hisVisitId: String? = null,
		val applyNo: String? = null,
		val applyStatus: String? = null,
		val applyStatusRaw: String? = null,
	)

	fun findByCureNo(cureNo: String): List<OrderRow> {
		return jdbc.query(
			"""
			SELECT $ORDER_COLS
			FROM his_order WHERE cure_no = ?
			  AND UPPER(TRIM(order_class)) NOT IN ('DIET', 'NURSE_LEVEL')
			""".trimIndent(),
			{ rs, _ -> mapOrder(rs) },
			cureNo.trim(),
		)
	}

	fun findByCureNoAndComboId(cureNo: String, comboId: String): List<OrderRow> {
		val combo = comboId.trim()
		if (combo.isEmpty()) return emptyList()
		return jdbc.query(
			"""
			SELECT $ORDER_COLS
			FROM his_order WHERE cure_no = ? AND combo_id = ?
			ORDER BY combo_seq ASC, his_order_id ASC
			""".trimIndent(),
			{ rs, _ -> mapOrder(rs) },
			cureNo.trim(),
			combo,
		)
	}

	fun findById(hisOrderId: String): OrderRow? {
		return jdbc.query(
			"""
			SELECT $ORDER_COLS
			FROM his_order WHERE his_order_id = ?
			""".trimIndent(),
			{ rs, _ -> mapOrder(rs) },
			hisOrderId.trim(),
		).firstOrNull()
	}

	fun findApplyNoById(hisOrderId: String): String? {
		val id = hisOrderId.trim()
		if (id.isEmpty()) return null
		return jdbc.query(
			"SELECT apply_no FROM his_order WHERE his_order_id = ? LIMIT 1",
			{ rs, _ -> rs.getString("apply_no") },
			id,
		).firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
	}

	fun updatePharmReviewStatus(hisOrderId: String, status: String, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE his_order SET
				pharm_review_status = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE his_order_id = ?
			""".trimIndent(),
			status,
			now,
			actor.empNo,
			actor.name,
			hisOrderId.trim(),
		)
	}

	/** 药师审方状态：PENDING/APPROVED/REJECTED；无列值返回 null。 */
	fun findPharmReviewStatus(hisOrderId: String): String? {
		val id = hisOrderId.trim()
		if (id.isEmpty()) return null
		return jdbc.query(
			"SELECT pharm_review_status FROM his_order WHERE his_order_id = ? LIMIT 1",
			{ rs, _ -> rs.getString("pharm_review_status") },
			id,
		).firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
	}

	/** 批量按 his_order_id 取镜像；空集合不查库。 */
	fun findByIds(hisOrderIds: Collection<String>): Map<String, OrderRow> {
		val ids = hisOrderIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (ids.isEmpty()) return emptyMap()
		val ph = ids.joinToString(",") { "?" }
		return jdbc.query(
			"""
			SELECT $ORDER_COLS
			FROM his_order WHERE his_order_id IN ($ph)
			""".trimIndent(),
			{ rs, _ -> mapOrder(rs) },
			*ids.toTypedArray(),
		).associateBy { it.hisOrderId }
	}

	fun markReviewed(
		hisOrderId: String,
		reviewStatus: String,
		remark: String?,
		requestId: String,
		actor: AuditActor,
	): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE his_order SET
				review_status = ?,
				review_time = ?,
				reviewer_id = ?,
				reviewer_name = ?,
				review_remark = ?,
				review_outbound_request_id = ?,
				review_changed = 0,
				review_prior_item = NULL,
				update_time = ?,
				update_by = ?,
				update_name = ?
			WHERE his_order_id = ?
			  AND review_status = ?
			""".trimIndent(),
			reviewStatus,
			now,
			actor.empNo,
			actor.name,
			remark?.trim()?.ifBlank { null },
			requestId,
			now,
			actor.empNo,
			actor.name,
			hisOrderId.trim(),
			OrderReviewStatuses.PENDING,
		)
	}

	fun markSkinTestResult(hisOrderId: String, resultCode: String, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE his_order SET
				skin_test_result = ?,
				update_time = ?,
				update_by = ?,
				update_name = ?
			WHERE his_order_id = ?
			""".trimIndent(),
			resultCode.trim(),
			now,
			actor.empNo,
			actor.name,
			hisOrderId.trim(),
		)
	}

	private fun mapOrder(rs: ResultSet) = OrderRow(
		hisOrderId = rs.getString("his_order_id"),
		comboId = rs.getString("combo_id")?.trim()?.ifBlank { null },
		comboSeq = rs.getObject("combo_seq")?.let { rs.getInt("combo_seq") },
		recipeId = rs.getString("recipe_id")?.trim()?.ifBlank { null },
		recipeSeq = rs.getString("recipe_seq")?.trim()?.ifBlank { null },
		cureNo = rs.getString("cure_no"),
		orderClass = rs.getString("order_class"),
		orderStatus = rs.getString("order_status"),
		itemCode = rs.getString("item_code"),
		itemName = rs.getString("item_name"),
		dose = rs.getString("dose"),
		doseUnit = rs.getString("dose_unit"),
		freqCode = rs.getString("freq_code"),
		freqName = rs.getString("freq_name"),
		routeCode = rs.getString("route_code"),
		routeName = rs.getString("route_name"),
		startTime = rs.getTimestamp("start_time")?.toInstant(),
		longTempFlag = rs.getString("long_temp_flag"),
		orderTime = rs.getTimestamp("order_time")?.toInstant(),
		skinTestRequired = rs.getObject("skin_test_required")?.let { rs.getInt("skin_test_required") == 1 } ?: false,
		skinTestResult = rs.getString("skin_test_result"),
		reviewStatus = rs.getString("review_status")?.trim()?.ifBlank { null } ?: OrderReviewStatuses.PENDING,
		reviewTime = rs.getTimestamp("review_time")?.toInstant(),
		reviewerId = rs.getString("reviewer_id"),
		reviewerName = rs.getString("reviewer_name"),
		reviewRemark = rs.getString("review_remark"),
		reviewOutboundRequestId = rs.getString("review_outbound_request_id"),
		reviewChanged = rs.getInt("review_changed") == 1,
		reviewPriorItem = rs.getString("review_prior_item"),
		patientId = rs.getString("patient_id"),
		hisVisitId = rs.getString("his_visit_id"),
		applyNo = rs.getString("apply_no"),
		applyStatus = rs.getString("apply_status"),
		applyStatusRaw = rs.getString("apply_status_raw"),
	)
}
