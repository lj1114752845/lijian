package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.api.dto.CareEvidenceReqItemVo
import com.ljq.nursing.modules.care.api.dto.CareScanStepVo
import com.ljq.nursing.modules.care.api.dto.CareTplItemPayload
import com.ljq.nursing.modules.care.api.dto.CareTplPayload

import com.ljq.nursing.modules.care.infra.CareTplJdbcRepository
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class CareTplServiceTest {

	@Mock
	lateinit var repo: CareTplJdbcRepository

	@Mock
	lateinit var metadata: MetadataJdbcRepository

	lateinit var service: CareTplService

	@BeforeEach
	fun setUp() {
		whenever(metadata.findEnabled("RISK_TAG")).thenReturn(
			listOf(
				MetadataJdbcRepository.MetadataRow(
					id = 1, enabled = 1, category = "RISK_TAG", code = "FALL", name = "跌",
					unit = null, sortOrder = 0, reserved1 = null, reserved2 = null, remark = null,
					createTime = null, createBy = null, createName = null,
					updateTime = null, updateBy = null, updateName = null,
				),
			),
		)
		service = CareTplService(repo, CareRiskTagCatalog(metadata), jacksonObjectMapper())
	}

	@Test
	fun `create rejects blank code`() {
		val ex = assertThrows(BizException::class.java) {
			service.create(CareTplPayload(code = " ", name = "跌倒"), admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insertTpl(any(), any())
	}

	@Test
	fun `create rejects duplicate code`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		val ex = assertThrows(BizException::class.java) {
			service.create(CareTplPayload(code = "FALL_CARE", name = "跌倒"), admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `create inserts trimmed row`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(null)
		val code = service.create(
			CareTplPayload(code = " FALL_CARE ", name = " 跌倒防护 "),
			admin(),
		)
		assertEquals("FALL_CARE", code)
		verify(repo).insertTpl(
			eq(
				CareTplJdbcRepository.TplRow(
					code = "FALL_CARE",
					name = "跌倒防护",
					memo = null,
					wardScope = "*",
					enabled = 1,
					sortNo = 0,
				),
			),
			any(),
		)
	}

	@Test
	fun `delete blocked when plans exist`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.countPlans("FALL_CARE")).thenReturn(2)
		val ex = assertThrows(BizException::class.java) { service.delete("FALL_CARE") }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).deleteTpl(any())
	}

	@Test
	fun `delete removes items then tpl`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.countPlans("FALL_CARE")).thenReturn(0)
		service.delete("FALL_CARE")
		verify(repo).deleteItemsByTpl("FALL_CARE")
		verify(repo).deleteTpl("FALL_CARE")
	}

	@Test
	fun `createItem rejects blank freq`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		val ex = assertThrows(BizException::class.java) {
			service.createItem(
				"FALL_CARE",
				CareTplItemPayload(itemCode = "X", itemName = "巡视", freq = " "),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createItem stores interval freq`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.findItemByCode("FALL_CARE", "PATROL_FALL")).thenReturn(null)
		service.createItem(
			"FALL_CARE",
			CareTplItemPayload(
				itemCode = "PATROL_FALL",
				itemName = "巡视",
				freq = "Q6H",
			),
			admin(),
		)
		verify(repo).insertItem(
			org.mockito.kotlin.check {
				assertEquals("PATROL_FALL", it.itemCode)
				assertEquals("q6h", it.freq)
			},
			any(),
		)
	}

	@Test
	fun `createItem normalizes once and named freq`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.findItemByCode("FALL_CARE", "ONCE_ITEM")).thenReturn(null)
		whenever(repo.findItemByCode("FALL_CARE", "TID_ITEM")).thenReturn(null)
		service.createItem(
			"FALL_CARE",
			CareTplItemPayload(itemCode = "ONCE_ITEM", itemName = "一次", freq = "st"),
			admin(),
		)
		service.createItem(
			"FALL_CARE",
			CareTplItemPayload(itemCode = "TID_ITEM", itemName = "一日三次", freq = "tid"),
			admin(),
		)
		verify(repo).insertItem(org.mockito.kotlin.check { assertEquals("ST", it.freq) }, any())
		verify(repo).insertItem(org.mockito.kotlin.check { assertEquals("TID", it.freq) }, any())
	}

	@Test
	fun `createItem rejects unknown risk tag code`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		val ex = assertThrows(BizException::class.java) {
			service.createItem(
				"FALL_CARE",
				CareTplItemPayload(
					itemCode = "TAG_X",
					itemName = "未知标",
					execType = "risk_tag",
					execRef = "NOT_EXIST",
					execAction = "set",
					autoExec = 1,
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insertItem(any(), any())
	}

	@Test
	fun `createItem accepts enabled risk tag code`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.findItemByCode("FALL_CARE", "TAG_FALL")).thenReturn(null)
		service.createItem(
			"FALL_CARE",
			CareTplItemPayload(
				itemCode = "TAG_FALL",
				itemName = "跌倒风险标",
				execType = "risk_tag",
				execRef = "fall",
				execAction = "set",
				autoExec = 1,
			),
			admin(),
		)
		verify(repo).insertItem(
			org.mockito.kotlin.check {
				assertEquals("risk_tag", it.execType)
				assertEquals("FALL", it.execRef)
				assertEquals(1, it.autoExec)
			},
			any(),
		)
	}

	@Test
	fun `createItem stores execLimit and evidenceReqs`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.findItemByCode("FALL_CARE", "EDU")).thenReturn(null)
		service.createItem(
			"FALL_CARE",
			CareTplItemPayload(
				itemCode = "EDU",
				itemName = "宣教",
				freq = "q2h",
				execLimit = 3,
				evidenceReqs = listOf(
					CareEvidenceReqItemVo(name = "宣教记录", requireNote = true),
				),
			),
			admin(),
		)
		verify(repo).insertItem(
			org.mockito.kotlin.check {
				assertEquals(3, it.execLimit)
				assertTrue(it.evidenceReqs.orEmpty().contains("requireNote"))
				assertTrue(it.evidenceReqs.orEmpty().contains("宣教记录"))
			},
			any(),
		)
	}

	@Test
	fun `createItem stores execLimit minus one as unlimited for interval`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.findItemByCode("FALL_CARE", "REOPEN")).thenReturn(null)
		service.createItem(
			"FALL_CARE",
			CareTplItemPayload(itemCode = "REOPEN", itemName = "可再开", freq = "q2h", execLimit = -1),
			admin(),
		)
		verify(repo).insertItem(org.mockito.kotlin.check { assertEquals(-1, it.execLimit) }, any())
	}

	@Test
	fun `createItem rejects zero execLimit for interval`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		val ex = assertThrows(BizException::class.java) {
			service.createItem(
				"FALL_CARE",
				CareTplItemPayload(itemCode = "X", itemName = "x", freq = "q2h", execLimit = 0),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insertItem(any(), any())
	}

	@Test
	fun `listItems maps execLimit and evidenceReqs to vo`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.listItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplJdbcRepository.ItemRow(
					id = "I1",
					tplCode = "FALL_CARE",
					itemCode = "EDU",
					itemName = "宣教",
					freq = "ST",
					execType = "patrol",
					execRef = null,
					execAction = null,
					autoExec = 0,
					execLimit = 1,
					evidenceReqs = """[{"name":"完成证据","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]""",
					beforeComplete = """[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"}]""",
					enabled = 1,
					sortNo = 10,
				),
			),
		)
		val list = service.listItems("FALL_CARE")
		assertEquals(1, list.size)
		assertEquals(1, list[0].execLimit)
		assertEquals(1, list[0].evidenceReqs.size)
		assertEquals("完成证据", list[0].evidenceReqs[0].name)
		assertTrue(list[0].evidenceReqs[0].requireNote)
		assertEquals(1, list[0].beforeComplete.size)
		assertEquals("pat.bedNo", list[0].beforeComplete[0].expect)
	}

	@Test
	fun `listItems leaves null execLimit when unset`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.listItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplJdbcRepository.ItemRow(
					id = "I1",
					tplCode = "FALL_CARE",
					itemCode = "P",
					itemName = "巡视",
					freq = "q2h",
					execType = "patrol",
					execRef = null,
					execAction = null,
					autoExec = 0,
					execLimit = null,
					evidenceReqs = null,
					beforeComplete = null,
					enabled = 1,
					sortNo = 10,
				),
			),
		)
		val row = service.listItems("FALL_CARE").single()
		assertNull(row.execLimit)
		assertTrue(row.evidenceReqs.isEmpty())
		assertTrue(row.beforeComplete.isEmpty())
	}

	@Test
	fun `createItem stores beforeComplete scan steps`() {
		whenever(repo.findTpl("FALL_CARE")).thenReturn(tpl())
		whenever(repo.findItemByCode("FALL_CARE", "SCAN")).thenReturn(null)
		service.createItem(
			"FALL_CARE",
			CareTplItemPayload(
				itemCode = "SCAN",
				itemName = "扫码巡视",
				freq = "ST",
				beforeComplete = listOf(
					CareScanStepVo(label = "床号", expect = "pat.bedNo", scope = "patient"),
					CareScanStepVo(label = "腕带", expect = "pat.cureNo", scope = "patient"),
				),
			),
			admin(),
		)
		verify(repo).insertItem(
			org.mockito.kotlin.check {
				assertTrue(it.beforeComplete.orEmpty().contains("pat.bedNo"))
				assertTrue(it.beforeComplete.orEmpty().contains("pat.cureNo"))
			},
			any(),
		)
	}

	private fun tpl() = CareTplJdbcRepository.TplRow(
		code = "FALL_CARE",
		name = "跌倒防护",
		memo = null,
		wardScope = "*",
		enabled = 1,
		sortNo = 10,
	)

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = emptyList(),
		permissions = listOf("plat:access"),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
