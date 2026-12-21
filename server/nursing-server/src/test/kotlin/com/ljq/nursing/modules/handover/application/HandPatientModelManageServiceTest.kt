package com.ljq.nursing.modules.handover.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.handover.api.dto.UpsertHandPatientModelRequest
import com.ljq.nursing.modules.handover.api.dto.UpsertHandPatientModelRuleRequest
import com.ljq.nursing.modules.handover.infra.HandPatientModelJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HandPatientModelManageServiceTest {

	@Mock
	lateinit var repo: HandPatientModelJdbcRepository

	lateinit var service: HandPatientModelManageService

	private val user = LoginUser(
		id = 1,
		empNo = "E01",
		name = "测",
		reserved = true,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	@BeforeEach
	fun setUp() {
		val mapper = jacksonObjectMapper()
		service = HandPatientModelManageService(
			repo,
			HandPatientModelResolver(JsonataEval(mapper)),
		)
	}

	@Test
	fun `createModel rejects blank code`() {
		val ex = assertThrows(BizException::class.java) {
			service.createModel(user, UpsertHandPatientModelRequest(code = " ", name = "x", fieldsJson = "[]"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createModel rejects invalid fieldsJson`() {
		val ex = assertThrows(BizException::class.java) {
			service.createModel(
				user,
				UpsertHandPatientModelRequest(
					code = "NORMAL",
					name = "普通",
					fieldsJson = """[{"code":"unknown_field"}]""",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insertModel(any(), any(), any(), anyOrNull(), any(), any(), any(), any(), any())
	}

	@Test
	fun `createModel rejects defaultJson that is not object`() {
		val ex = assertThrows(BizException::class.java) {
			service.createModel(
				user,
				UpsertHandPatientModelRequest(
					code = "NORMAL",
					name = "普通",
					fieldsJson = """[{"code":"focus_note"}]""",
					defaultJson = "1 + 1",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insertModel(any(), any(), any(), anyOrNull(), any(), any(), any(), any(), any())
	}

	@Test
	fun `createModel rejects defaultJson with unknown field`() {
		val ex = assertThrows(BizException::class.java) {
			service.createModel(
				user,
				UpsertHandPatientModelRequest(
					code = "NORMAL",
					name = "普通",
					fieldsJson = """[{"code":"focus_note"}]""",
					defaultJson = """{"foo":"x"}""",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insertModel(any(), any(), any(), anyOrNull(), any(), any(), any(), any(), any())
	}

	@Test
	fun `createModel succeeds`() {
		whenever(repo.findModelByCode("NORMAL")).thenReturn(null)
		whenever(
			repo.insertModel(any(), any(), any(), anyOrNull(), any(), any(), any(), any(), any()),
		).thenReturn(9L)
		whenever(repo.findModelById(9L)).thenReturn(
			HandPatientModelJdbcRepository.ModelManageRow(
				id = 9,
				code = "NORMAL",
				name = "普通交班",
				fieldsJson = """[{"code":"focus_note","required":true}]""",
				defaultJson = """{"focus_note":"ok"}""",
				sortOrder = 10,
				enabled = 1,
			),
		)
		val vo = service.createModel(
			user,
			UpsertHandPatientModelRequest(
				code = "normal",
				name = "普通交班",
				fieldsJson = """[{"code":"focus_note","required":true}]""",
				defaultJson = """{"focus_note":"ok"}""",
				sortOrder = 10,
				enabled = 1,
			),
		)
		assertEquals(9L, vo.id)
		assertEquals("NORMAL", vo.code)
		verify(repo).insertModel(
			eq("NORMAL"),
			eq("普通交班"),
			eq("""[{"code":"focus_note","required":true}]"""),
			eq("""{"focus_note":"ok"}"""),
			eq(10),
			eq(1),
			any(),
			eq("E01"),
			eq("测"),
		)
	}

	@Test
	fun `deleteModel blocked when rules reference`() {
		whenever(repo.findModelById(1L)).thenReturn(
			HandPatientModelJdbcRepository.ModelManageRow(
				id = 1,
				code = "SBAR",
				name = "SBAR",
				fieldsJson = "[]",
				defaultJson = null,
				sortOrder = 0,
				enabled = 1,
			),
		)
		whenever(repo.countRulesByModelCode("SBAR")).thenReturn(2)
		val ex = assertThrows(BizException::class.java) { service.deleteModel(1L) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).deleteModel(any())
	}

	@Test
	fun `createRule requires existing model`() {
		whenever(repo.findModelByCode("MISSING")).thenReturn(null)
		val ex = assertThrows(BizException::class.java) {
			service.createRule(
				user,
				UpsertHandPatientModelRuleRequest(
					modelCode = "MISSING",
					priority = 10,
					matchJson = "true",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createRule normalizes blank match to true`() {
		whenever(repo.findModelByCode("NORMAL")).thenReturn(
			HandPatientModelJdbcRepository.ModelManageRow(
				id = 1,
				code = "NORMAL",
				name = "普通",
				fieldsJson = "[]",
				defaultJson = null,
				sortOrder = 0,
				enabled = 1,
			),
		)
		whenever(
			repo.insertRule(any(), any(), any(), any(), any(), any(), any(), any()),
		).thenReturn(3L)
		whenever(repo.findRuleById(3L)).thenReturn(
			HandPatientModelJdbcRepository.RuleManageRow(
				id = 3,
				modelCode = "NORMAL",
				priority = 10,
				matchJson = "true",
				wardCode = "",
				enabled = 1,
			),
		)
		val vo = service.createRule(
			user,
			UpsertHandPatientModelRuleRequest(
				modelCode = "NORMAL",
				priority = 10,
				matchJson = "  ",
				wardCode = null,
			),
		)
		assertEquals(3L, vo.id)
		assertEquals("", vo.wardCode)
		verify(repo).insertRule(
			eq("NORMAL"),
			eq(10),
			eq("true"),
			eq(""),
			eq(1),
			any(),
			eq("E01"),
			eq("测"),
		)
	}

	@Test
	fun `createRule rejects invalid jsonata`() {
		whenever(repo.findModelByCode("NORMAL")).thenReturn(
			HandPatientModelJdbcRepository.ModelManageRow(
				id = 1,
				code = "NORMAL",
				name = "普通",
				fieldsJson = "[]",
				defaultJson = null,
				sortOrder = 0,
				enabled = 1,
			),
		)
		val ex = assertThrows(BizException::class.java) {
			service.createRule(
				user,
				UpsertHandPatientModelRuleRequest(
					modelCode = "NORMAL",
					priority = 10,
					matchJson = "!!!not jsonata",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insertRule(any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `normalizeMatchExpr accepts category expression`() {
		assertEquals("""category = "DISCHARGE"""", service.normalizeMatchExpr("""category = "DISCHARGE""""))
	}
}
