package com.ljq.nursing.modules.his.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.orderexec.domain.OrderReviewStatuses
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mockingDetails
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.Timestamp
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class HisClinicalInboundJdbcRepositoryTest {

	@Mock lateinit var jdbc: JdbcTemplate
	@Mock lateinit var visits: CoreVisitJdbcRepository

	@Test
	fun `markComboNeedRereview resets siblings that are not pending`() {
		whenever(jdbc.update(any<String>(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(2)
		val repo = HisClinicalInboundJdbcRepository(jdbc, visits)
		val actor = AuditActor(empNo = "N1", name = "赵护士", at = Instant.parse("2026-03-21T08:00:00Z"))
		val n = repo.markComboNeedRereview("C1", "CB1", "O-NEW", actor)
		assertEquals(2, n)
		val sql = ArgumentCaptor.forClass(String::class.java)
		verify(jdbc).update(
			sql.capture(),
			eq(OrderReviewStatuses.PENDING),
			eq(Timestamp.from(actor.at)),
			eq("N1"),
			eq("赵护士"),
			eq("C1"),
			eq("CB1"),
			eq("O-NEW"),
			eq(OrderReviewStatuses.PENDING),
		)
		assertEquals(true, sql.value.contains("combo_id"))
		assertEquals(true, sql.value.contains("review_status <>"))
	}

	@Test
	fun `visit attribute updates delegate to patient owner without HIS SQL`() {
		val actor = AuditActor(empNo = "HIS", name = "HIS同步", at = Instant.parse("2026-03-21T08:00:00Z"))
		whenever(visits.updateNurseLevel("C1", "II", actor)).thenReturn(1)
		whenever(visits.updateDiet("C1", "DIET_LOW_SALT", "低盐饮食", actor)).thenReturn(1)
		val repo = HisClinicalInboundJdbcRepository(jdbc, visits)

		assertEquals(1, repo.updateVisitNurseLevel("C1", "II", actor))
		assertEquals(1, repo.updateVisitDiet("C1", "DIET_LOW_SALT", "低盐饮食", actor))

		verify(visits).updateNurseLevel("C1", "II", actor)
		verify(visits).updateDiet("C1", "DIET_LOW_SALT", "低盐饮食", actor)
		verifyNoInteractions(jdbc)
	}

	/**
	 * 医嘱重推（updateOrder/重发 createOrder）报文不带 applyNo：
	 * upsert 不得把 linkApplyNoToOrder 已建立的申请关联清成 NULL，
	 * 否则后续检查检验状态推送按 apply_no 定位全部 skipped。
	 */
	@Test
	fun `upsertOrder re-push without applyNo keeps existing apply_no link`() {
		whenever(jdbc.query(anyString(), any<RowMapper<*>>(), any())).thenReturn(emptyList<Any>())
		// vararg update 用 doReturn 宽匹配（Mockito 对 vararg any 数组整体匹配）
		org.mockito.Mockito.doReturn(1).whenever(jdbc).update(anyString(), ArgumentMatchers.any<Array<Any?>>())
		val repo = HisClinicalInboundJdbcRepository(jdbc, visits)
		val actor = AuditActor(empNo = "HIS", name = "HIS同步", at = Instant.parse("2026-03-21T08:00:00Z"))
		repo.upsertOrder(
			hisOrderId = "O1", comboId = null, comboSeq = null, recipeId = null, recipeSeq = null,
			patientId = "P1", hisVisitId = "V1", cureNo = "ZY1",
			orderClass = "EXAM", longTempFlag = "TEMP", orderControl = null, orderStatus = "ACTIVE",
			itemCode = "CT1", itemName = "胸部CT", dose = null, doseUnit = null,
			freqCode = null, freqName = null, routeCode = null, routeName = null,
			startTime = null, stopTime = null, orderTime = null, verifyTime = null,
			doctorId = null, doctorName = null, verifyNurseId = null, verifyNurseName = null,
			applyNo = null, specimenType = null, bloodComponent = null,
			skinTestRequired = null, skinTestResult = null,
			qty = null, qtyUnit = null, remark = null, extProperties = null,
			hisSyncTime = null, actor = actor,
		)
		val insertCall = mockingDetails(jdbc).invocations.first {
			it.method.name == "update" && (it.arguments[0] as? String)?.contains("INSERT INTO his_order") == true
		}
		val sql = insertCall.arguments[0] as String
		assertTrue(
			sql.contains("apply_no = COALESCE(VALUES(apply_no), apply_no)"),
			"重推不带 applyNo 时须保留已有关联（COALESCE），不得 VALUES 直覆盖",
		)
	}
}
