package com.ljq.nursing.modules.care.application.trigger

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareEventTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

/**
 * `Data` 契约守护：
 * - SHEET / TASK 的键是闭合集合，声明在 [TriggerContextBuilder] 的 companion 供 lint 使用，
 *   这里断言构建结果与之逐键一致——改了 builder 却忘了改常量，测试直接红。
 * - HIS 入站的病人身份必须取本次触发，而不是报文里的（批量报文含多个病人）。
 */
class TriggerContextBuilderTest {
	private val mapper = ObjectMapper()
	private val builder = TriggerContextBuilder(mapper)

	private fun ctx(source: TriggerSource, patientId: String = "P1", visitId: String? = "V1", cureNo: String = "C1") =
		CareEventContext(
			source = source,
			patientId = patientId,
			visitId = visitId,
			cureNo = cureNo,
			operatorEmpNo = "E1",
			operatorName = "护士",
		)

	@Test
	fun `sheet Data keys match declared closed set`() {
		val now = Instant.now()
		val source = TriggerSource.Sheet(
			sheetCode = "FALL_RISK",
			sheetName = "跌倒评估",
			sheetCategory = "ASSESS",
			recordId = "R1",
			score = BigDecimal("12"),
			recordTime = now,
			submitTime = now,
			signTime = now,
			status = 2,
			signerId = "E1",
			signerName = "护士",
			details = mapOf("q1" to mapOf("Value" to "1", "MappingCode" to "L")),
			qc = emptyMap(),
			at = now,
		)
		val data = builder.build(ctx(source))["Data"]!!
		assertEquals(
			TriggerContextBuilder.SHEET_DATA_KEYS,
			data.fieldNames().asSequence().toSet(),
			"SHEET 的 Data 键变了：同步更新 TriggerContextBuilder.SHEET_DATA_KEYS",
		)
	}

	@Test
	fun `root keys match declared closed set`() {
		val source = TriggerSource.Task(
			row = taskRow(),
			completeAt = Instant.now(),
			completeBy = "E1",
			completeName = "护士",
			overdue = false,
			proofs = emptyList(),
			evidenceKey = null,
			evidence = emptyMap(),
		)
		val root = builder.build(ctx(source))
		assertEquals(
			TriggerContextBuilder.ROOT_KEYS,
			root.fieldNames().asSequence().toSet(),
			"顶层键变了：源数据应进 Data；确属环境键再同步 TriggerContextBuilder.ROOT_KEYS",
		)
	}

	@Test
	fun `task Data keys match declared closed set`() {
		val source = TriggerSource.Task(
			row = taskRow(),
			completeAt = Instant.now(),
			completeBy = "E1",
			completeName = "护士",
			overdue = false,
			proofs = emptyList(),
			evidenceKey = null,
			evidence = emptyMap(),
		)
		val data = builder.build(ctx(source))["Data"]!!
		assertEquals(
			TriggerContextBuilder.TASK_DATA_KEYS,
			data.fieldNames().asSequence().toSet(),
			"TASK 的 Data 键变了：同步更新 TriggerContextBuilder.TASK_DATA_KEYS",
		)
	}

	@Test
	fun `inbound Data overrides report identity with this trigger's patient`() {
		// 报文是整批的（含 B 病人的诊疗号/就诊号），触发属于 A 病人
		val source = TriggerSource.HisInbound(
			eventCode = "ORDER_EXEC_PLAN",
			eventId = "EV1",
			category = "ORDER",
			fields = mapOf(
				"cureNo" to "C-B",
				"patientId" to "P-B",
				"visitId" to "V-B",
				"plans" to listOf(mapOf("execPlanId" to "EP-1")),
			),
			payloadJson = "{}",
			at = Instant.now(),
		)
		val data = builder.build(ctx(source, patientId = "P-A", visitId = "V-A", cureNo = "C-A"))["Data"]!!
		assertEquals("C-A", data["cureNo"].asText())
		assertEquals("P-A", data["patientId"].asText())
		assertEquals("V-A", data["visitId"].asText())
		// 报文自身的业务字段仍然保留
		assertEquals("EP-1", data["plans"][0]["execPlanId"].asText())
	}

	@Test
	fun `inbound Data drops foreign visitId when trigger has none`() {
		val source = TriggerSource.HisInbound(
			eventCode = "CUSTOM_REHAB_NOTICE",
			eventId = "EV2",
			category = "CUSTOM",
			fields = mapOf("cureNo" to "C-B", "visitId" to "V-B", "planName" to "康复计划"),
			payloadJson = "{}",
			at = Instant.now(),
		)
		val data = builder.build(ctx(source, visitId = null, cureNo = "C-A"))["Data"]!!
		assertEquals("C-A", data["cureNo"].asText())
		assertEquals(false, data.has("visitId"), "不知道本次就诊号时不得残留报文里别人的 visitId")
		assertEquals("康复计划", data["planName"].asText())
	}

	/** 时间列全给值：null 的时间键会被 [TriggerContextBuilder] 省略（putTime），全量断言需全非空。 */
	private fun taskRow() = NurseTaskJdbcRepository.TaskRow(
		id = "T1",
		careItemId = null,
		taskType = "patrol",
		title = "巡视",
		content = null,
		usageText = null,
		freq = "q2h",
		status = 2,
		patientId = "P1",
		visitId = "V1",
		cureNo = "C1",
		listRankTime = Instant.now(),
		planTime = Instant.now(),
		dueTime = Instant.now(),
		executorEmpNo = "E1",
		executorName = "护士",
		sourceType = NurseTaskSourceTypes.CARE_RULE,
		sourceRefId = "R1:p",
		sourceEvent = CareEventTypes.SHEET_ARCHIVED,
		sourceRecordId = "R1",
		sourceSubCode = "RULE1",
		sheetCode = null,
		payload = """{"a":1}""",
		completeTime = Instant.now(),
		completeBy = "E1",
		completeName = "护士",
		createTime = Instant.now(),
		createBy = "E1",
		createName = "护士",
		updateTime = Instant.now(),
		updateBy = "E1",
		updateName = "护士",
	)
}
