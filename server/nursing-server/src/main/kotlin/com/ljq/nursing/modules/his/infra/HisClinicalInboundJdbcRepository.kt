package com.ljq.nursing.modules.his.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.orderexec.domain.HisOrderReviewPolicy
import com.ljq.nursing.modules.orderexec.domain.OrderReviewStatuses
import com.ljq.nursing.modules.orderexec.domain.VisitAttrOrderClasses
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.Timestamp
import java.time.Instant

@Repository
class HisClinicalInboundJdbcRepository(
	private val jdbc: JdbcTemplate,
	private val visits: CoreVisitJdbcRepository,
) {
	data class LabItemIn(
		val itemCode: String?,
		val itemName: String?,
		val resultValue: String?,
		val resultUnit: String?,
		val refRange: String?,
		val abnormalFlag: String?,
		val extProperties: String? = null,
	)

	fun orderExists(hisOrderId: String): Boolean =
		exists("SELECT COUNT(1) FROM his_order WHERE his_order_id = ?", hisOrderId.trim())
	fun labReportExists(reportId: String): Boolean =
		exists("SELECT COUNT(1) FROM his_lab_report WHERE report_id = ?", reportId.trim())

	fun examReportExists(reportId: String): Boolean =
		exists("SELECT COUNT(1) FROM his_exam_report WHERE report_id = ?", reportId.trim())

	/** 就诊属性由 patient owner 落库；保留显式入口供医嘱同步复用。 */
	fun updateVisitNurseLevel(cureNo: String, nurseLevel: String, actor: AuditActor): Int =
		visits.updateNurseLevel(cureNo, nurseLevel, actor)

	/** 饮食医嘱 → 就诊属性（不进执行任务）。 */
	fun updateVisitDiet(cureNo: String, dietCode: String?, dietName: String?, actor: AuditActor): Int =
		visits.updateDiet(cureNo, dietCode, dietName, actor)

	/** 属性类误入时清掉镜像行。 */
	fun deleteOrder(hisOrderId: String): Int =
		jdbc.update("DELETE FROM his_order WHERE his_order_id = ?", hisOrderId.trim())

	/** 已存在医嘱的诊疗号；无行返回 null。 */
	fun findOrderCureNo(hisOrderId: String): String? {
		val id = hisOrderId.trim()
		if (id.isEmpty()) return null
		return jdbc.query(
			"SELECT cure_no FROM his_order WHERE his_order_id = ? LIMIT 1",
			{ rs, _ -> rs.getString("cure_no") },
			id,
		).firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
	}

	/** 医嘱取消/作废时定位输血病例：诊疗号 + 用血申请单号 + 医嘱类别。 */
	data class OrderCancelInfo(
		val cureNo: String,
		val applyNo: String?,
		val orderClass: String?,
	)

	fun findOrderCancelInfo(hisOrderId: String): OrderCancelInfo? {
		val id = hisOrderId.trim()
		if (id.isEmpty()) return null
		return jdbc.query(
			"SELECT cure_no, apply_no, order_class FROM his_order WHERE his_order_id = ? LIMIT 1",
			{ rs, _ ->
				OrderCancelInfo(
					cureNo = rs.getString("cure_no")?.trim().orEmpty(),
					applyNo = rs.getString("apply_no")?.trim()?.takeIf { it.isNotEmpty() },
					orderClass = rs.getString("order_class")?.trim()?.takeIf { it.isNotEmpty() },
				)
			},
			id,
		).firstOrNull()?.takeIf { it.cureNo.isNotEmpty() }
	}
	fun updateOrderStatus(hisOrderId: String, orderStatus: String, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE his_order SET
				order_status = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE his_order_id = ?
			""".trimIndent(),
			orderStatus.trim().uppercase(),
			now,
			actor.empNo,
			actor.name,
			hisOrderId.trim(),
		)
	}

	/**
	 * 检查检验申请入站：申请携带医嘱号时回写 his_order.apply_no 建立关联。
	 * 医嘱先建（apply_no 空）、申请后到，状态展示按 apply_no 定位须先有此关联。
	 * 只补 apply_no（COALESCE 不覆盖已有关联），不动医嘱本体/审嘱/状态。
	 */
	fun linkApplyNoToOrder(hisOrderId: String, applyNo: String, actor: AuditActor): Int {
		val oid = hisOrderId.trim()
		val no = applyNo.trim()
		if (oid.isEmpty() || no.isEmpty()) return 0
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE his_order SET
				apply_no = COALESCE(apply_no, ?),
				update_time = ?, update_by = ?, update_name = ?
			WHERE his_order_id = ?
			""".trimIndent(),
			no,
			now,
			actor.empNo,
			actor.name,
			oid,
		)
	}

	/**
	 * 检查检验申请状态展示态更新（按申请单号 apply_no 定位，索引 idx_his_order_apply）。
	 * 只改 apply_status/apply_status_raw，不动医嘱本体与审嘱；无匹配医嘱返回 0（调用方 skipped）。
	 * 标准5态由 adapter 归一，护理核心不再猜码。
	 */
	fun updateApplyStatusByApplyNo(applyNo: String, applyStatus: String, applyStatusRaw: String?, actor: AuditActor): Int {
		val no = applyNo.trim()
		if (no.isEmpty()) return 0
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE his_order SET
				apply_status = ?,
				apply_status_raw = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE apply_no = ?
			""".trimIndent(),
			applyStatus.trim().uppercase(),
			applyStatusRaw?.trim()?.ifBlank { null },
			now,
			actor.empNo,
			actor.name,
			no,
		)
	}

	/** @return true 新建；属性类（饮食/护理级别）禁止写入 */
	fun upsertOrder(
		hisOrderId: String,
		comboId: String?,
		comboSeq: Int?,
		recipeId: String?,
		recipeSeq: String?,
		patientId: String?,
		hisVisitId: String?,
		cureNo: String,
		orderClass: String,
		longTempFlag: String?,
		orderControl: String?,
		orderStatus: String?,
		itemCode: String?,
		itemName: String?,
		dose: String?,
		doseUnit: String?,
		freqCode: String?,
		freqName: String?,
		routeCode: String?,
		routeName: String?,
		startTime: Instant?,
		stopTime: Instant?,
		orderTime: Instant?,
		verifyTime: Instant?,
		doctorId: String?,
		doctorName: String?,
		verifyNurseId: String?,
		verifyNurseName: String?,
		applyNo: String?,
		specimenType: String?,
		bloodComponent: String?,
		skinTestRequired: Boolean?,
		skinTestResult: String?,
		qty: BigDecimal?,
		qtyUnit: String?,
		remark: String?,
		extProperties: String?,
		hisSyncTime: Instant?,
		actor: AuditActor,
	): Boolean {
		if (VisitAttrOrderClasses.isVisitAttr(orderClass)) {
			deleteOrder(hisOrderId)
			return false
		}
		val existing = findOrderReviewSnapshot(hisOrderId.trim())
		val created = existing == null
		val decision = HisOrderReviewPolicy.decide(
			existing = existing,
			incoming = HisOrderReviewPolicy.Incoming(
				itemCode = itemCode,
				itemName = itemName,
				dose = dose,
				doseUnit = doseUnit,
				freqCode = freqCode,
				routeCode = routeCode,
				orderControl = orderControl,
				startTimeKey = startTime?.toString(),
				stopTimeKey = stopTime?.toString(),
				skinTestRequired = skinTestRequired,
				orderStatus = orderStatus,
			),
		)
		val keep = if (!decision.clearReviewMeta) existing else null
		val reviewTime = keep?.reviewTime
		val reviewerId = keep?.reviewerId
		val reviewerName = keep?.reviewerName
		val reviewRemark = keep?.reviewRemark
		val reviewOutboundRequestId = keep?.reviewOutboundRequestId
		val now = Timestamp.from(actor.at)
		val skin = when (skinTestRequired) {
			true -> 1
			false -> 0
			null -> null
		}
		val placeholders = List(49) { "?" }.joinToString(",")
		jdbc.update(
			"""
			INSERT INTO his_order (
				his_order_id, combo_id, combo_seq, recipe_id, recipe_seq, patient_id, his_visit_id, cure_no,
				order_class, long_temp_flag, order_control, order_status,
				item_code, item_name, dose, dose_unit, freq_code, freq_name, route_code, route_name,
				start_time, stop_time, order_time, verify_time,
				doctor_id, doctor_name, verify_nurse_id, verify_nurse_name,
				apply_no, specimen_type, blood_component, skin_test_required, skin_test_result,
				qty, qty_unit, remark, ext_properties, review_status,
				review_time, reviewer_id, reviewer_name, review_remark, review_outbound_request_id,
				review_changed, review_prior_item, his_sync_time,
				create_time, create_by, create_name
			) VALUES ($placeholders)
			ON DUPLICATE KEY UPDATE
				combo_id = VALUES(combo_id),
				combo_seq = VALUES(combo_seq),
				recipe_id = VALUES(recipe_id),
				recipe_seq = VALUES(recipe_seq),
				patient_id = VALUES(patient_id),
				his_visit_id = VALUES(his_visit_id),
				cure_no = VALUES(cure_no),
				order_class = VALUES(order_class),
				long_temp_flag = VALUES(long_temp_flag),
				order_control = VALUES(order_control),
				order_status = VALUES(order_status),
				item_code = VALUES(item_code),
				item_name = VALUES(item_name),
				dose = VALUES(dose),
				dose_unit = VALUES(dose_unit),
				freq_code = VALUES(freq_code),
				freq_name = VALUES(freq_name),
				route_code = VALUES(route_code),
				route_name = VALUES(route_name),
				start_time = VALUES(start_time),
				stop_time = VALUES(stop_time),
				order_time = VALUES(order_time),
				verify_time = VALUES(verify_time),
				doctor_id = VALUES(doctor_id),
				doctor_name = VALUES(doctor_name),
				verify_nurse_id = VALUES(verify_nurse_id),
				verify_nurse_name = VALUES(verify_nurse_name),
				-- 重推医嘱报文不带 applyNo：保留 linkApplyNoToOrder 已建立的申请关联，不得清成 NULL
				apply_no = COALESCE(VALUES(apply_no), apply_no),
				specimen_type = VALUES(specimen_type),
				blood_component = VALUES(blood_component),
				skin_test_required = VALUES(skin_test_required),
				skin_test_result = VALUES(skin_test_result),
				qty = VALUES(qty),
				qty_unit = VALUES(qty_unit),
				remark = VALUES(remark),
				ext_properties = VALUES(ext_properties),
				review_status = VALUES(review_status),
				review_time = VALUES(review_time),
				reviewer_id = VALUES(reviewer_id),
				reviewer_name = VALUES(reviewer_name),
				review_remark = VALUES(review_remark),
				review_outbound_request_id = VALUES(review_outbound_request_id),
				review_changed = VALUES(review_changed),
				review_prior_item = VALUES(review_prior_item),
				his_sync_time = VALUES(his_sync_time),
				update_time = VALUES(create_time),
				update_by = VALUES(create_by),
				update_name = VALUES(create_name)
			""".trimIndent(),
			hisOrderId.trim(),
			comboId?.trim()?.ifBlank { null }, comboSeq,
			recipeId?.trim()?.ifBlank { null }, recipeSeq?.trim()?.ifBlank { null },
			patientId, hisVisitId, cureNo.trim(),
			orderClass, longTempFlag, orderControl, orderStatus,
			itemCode, itemName, dose, doseUnit, freqCode, freqName, routeCode, routeName,
			ts(startTime), ts(stopTime), ts(orderTime), ts(verifyTime),
			doctorId, doctorName, verifyNurseId, verifyNurseName,
			applyNo, specimenType, bloodComponent, skin, skinTestResult,
			qty, qtyUnit, remark, extProperties,
			decision.reviewStatus,
			ts(reviewTime), reviewerId, reviewerName, reviewRemark, reviewOutboundRequestId,
			if (decision.reviewChanged) 1 else 0,
			decision.reviewPriorItem,
			ts(hisSyncTime ?: actor.at),
			now, actor.empNo, actor.name,
		)
		val combo = comboId?.trim()?.ifBlank { null }
		if (combo != null && (created || decision.reviewChanged)) {
			markComboNeedRereview(cureNo.trim(), combo, hisOrderId.trim(), actor)
		}
		return created
	}

	/** 组成组内任一条新开或改开立：同组已审行一并待重审。 */
	fun markComboNeedRereview(cureNo: String, comboId: String, exceptOrderId: String, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE his_order SET
				review_status = ?,
				review_changed = 1,
				review_prior_item = COALESCE(review_prior_item, item_name),
				review_time = NULL,
				reviewer_id = NULL,
				reviewer_name = NULL,
				review_remark = NULL,
				review_outbound_request_id = NULL,
				update_time = ?,
				update_by = ?,
				update_name = ?
			WHERE cure_no = ? AND combo_id = ? AND his_order_id <> ?
			  AND review_status <> ?
			""".trimIndent(),
			OrderReviewStatuses.PENDING,
			now,
			actor.empNo,
			actor.name,
			cureNo.trim(),
			comboId.trim(),
			exceptOrderId.trim(),
			OrderReviewStatuses.PENDING,
		)
	}

	private fun findOrderReviewSnapshot(hisOrderId: String): HisOrderReviewPolicy.Existing? {
		val list = jdbc.query(
			"""
			SELECT review_status, review_changed, review_prior_item,
				review_time, reviewer_id, reviewer_name, review_remark, review_outbound_request_id,
				item_code, item_name, dose, dose_unit, freq_code, route_code, order_control,
				start_time, stop_time, skin_test_required
			FROM his_order WHERE his_order_id = ?
			""".trimIndent(),
			{ rs, _ ->
				val skinObj = rs.getObject("skin_test_required")
				val skin = when (skinObj) {
					null -> null
					is Number -> skinObj.toInt() == 1
					else -> null
				}
				HisOrderReviewPolicy.Existing(
					reviewStatus = rs.getString("review_status") ?: "PENDING",
					reviewChanged = rs.getInt("review_changed") == 1,
					reviewPriorItem = rs.getString("review_prior_item"),
					reviewTime = rs.getTimestamp("review_time")?.toInstant(),
					reviewerId = rs.getString("reviewer_id"),
					reviewerName = rs.getString("reviewer_name"),
					reviewRemark = rs.getString("review_remark"),
					reviewOutboundRequestId = rs.getString("review_outbound_request_id"),
					itemCode = rs.getString("item_code"),
					itemName = rs.getString("item_name"),
					dose = rs.getString("dose"),
					doseUnit = rs.getString("dose_unit"),
					freqCode = rs.getString("freq_code"),
					routeCode = rs.getString("route_code"),
					orderControl = rs.getString("order_control"),
					startTimeKey = rs.getTimestamp("start_time")?.toInstant()?.toString(),
					stopTimeKey = rs.getTimestamp("stop_time")?.toInstant()?.toString(),
					skinTestRequired = skin,
				)
			},
			hisOrderId,
		)
		return list.firstOrNull()
	}
	fun upsertLabReport(
		reportId: String,
		cureNo: String,
		applyNo: String?,
		hisOrderId: String?,
		reportTime: Instant?,
		labDoctorId: String?,
		labDoctorName: String?,
		sourceSystem: String?,
		sourceUrl: String?,
		extProperties: String?,
		actor: AuditActor,
	): Boolean {
		val created = !labReportExists(reportId)
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO his_lab_report (
				report_id, cure_no, apply_no, his_order_id, report_time,
				lab_doctor_id, lab_doctor_name, source_system, source_url, ext_properties,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
			ON DUPLICATE KEY UPDATE
				cure_no = VALUES(cure_no),
				apply_no = VALUES(apply_no),
				his_order_id = VALUES(his_order_id),
				report_time = VALUES(report_time),
				lab_doctor_id = VALUES(lab_doctor_id),
				lab_doctor_name = VALUES(lab_doctor_name),
				source_system = VALUES(source_system),
				source_url = VALUES(source_url),
				ext_properties = VALUES(ext_properties),
				update_time = VALUES(create_time),
				update_by = VALUES(create_by),
				update_name = VALUES(create_name)
			""".trimIndent(),
			reportId.trim(), cureNo.trim(), applyNo, hisOrderId, ts(reportTime),
			labDoctorId, labDoctorName, sourceSystem, sourceUrl, extProperties,
			now, actor.empNo, actor.name,
		)
		return created
	}

	fun replaceLabItems(reportId: String, items: List<LabItemIn>, actor: AuditActor) {
		val id = reportId.trim()
		jdbc.update("DELETE FROM his_lab_result_item WHERE report_id = ?", id)
		if (items.isEmpty()) return
		val now = Timestamp.from(actor.at)
		jdbc.batchUpdate(
			"""
			INSERT INTO his_lab_result_item (
				report_id, item_code, item_name, result_value, result_unit, ref_range,
				abnormal_flag, ext_properties, create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			items.map { item ->
				arrayOf<Any?>(
					id, item.itemCode, item.itemName, item.resultValue, item.resultUnit, item.refRange,
					item.abnormalFlag, item.extProperties,
					now, actor.empNo, actor.name,
				)
			},
		)
	}

	/** @return true 新建 */
	fun upsertExamReport(
		reportId: String,
		cureNo: String,
		applyNo: String?,
		examCode: String?,
		examName: String?,
		findings: String?,
		conclusion: String?,
		reportTime: Instant?,
		reportDoctorId: String?,
		reportDoctorName: String?,
		sourceSystem: String?,
		extProperties: String?,
		reportImageUrl: String?,
		imageNo: String?,
		actor: AuditActor,
	): Boolean {
		val created = !examReportExists(reportId)
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO his_exam_report (
				report_id, cure_no, apply_no, exam_code, exam_name, findings, conclusion,
				report_time, report_doctor_id, report_doctor_name, source_system, ext_properties,
				report_image_url, image_no,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
			ON DUPLICATE KEY UPDATE
				cure_no = VALUES(cure_no),
				apply_no = VALUES(apply_no),
				exam_code = VALUES(exam_code),
				exam_name = VALUES(exam_name),
				findings = VALUES(findings),
				conclusion = VALUES(conclusion),
				report_time = VALUES(report_time),
				report_doctor_id = VALUES(report_doctor_id),
				report_doctor_name = VALUES(report_doctor_name),
				source_system = VALUES(source_system),
				ext_properties = VALUES(ext_properties),
				report_image_url = VALUES(report_image_url),
				image_no = VALUES(image_no),
				update_time = VALUES(create_time),
				update_by = VALUES(create_by),
				update_name = VALUES(create_name)
			""".trimIndent(),
			reportId.trim(), cureNo.trim(), applyNo, examCode, examName, findings, conclusion,
			ts(reportTime), reportDoctorId, reportDoctorName, sourceSystem, extProperties,
			reportImageUrl, imageNo,
			now, actor.empNo, actor.name,
		)
		return created
	}

	private fun exists(sql: String, key: String): Boolean {
		val n = jdbc.queryForObject(sql, Int::class.javaObjectType, key) ?: 0
		return n > 0
	}

	private fun ts(instant: Instant?): Timestamp? = instant?.let { Timestamp.from(it) }
}
