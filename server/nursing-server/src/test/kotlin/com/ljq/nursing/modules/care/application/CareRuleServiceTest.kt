package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.care.api.dto.CareRulePayload
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CareRuleServiceTest {

	@Mock
	lateinit var repo: CareRuleJdbcRepository

	@Mock
	lateinit var metadata: com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository

	lateinit var service: CareRuleService

	@BeforeEach
	fun setUp() {
		val mapper = jacksonObjectMapper()
		whenever(metadata.findEnabled("RISK_TAG")).thenReturn(
			listOf(
				com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository.MetadataRow(
					id = 1, enabled = 1, category = "RISK_TAG", code = "FALL", name = "跌",
					unit = null, sortOrder = 0, reserved1 = null, reserved2 = null, remark = null,
					createTime = null, createBy = null, createName = null,
					updateTime = null, updateBy = null, updateName = null,
				),
			),
		)
		service = CareRuleService(
			repo,
			CareWhenEvaluator(
				mapper,
				JsonataEval(mapper),
				com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder(mapper),
			),
			CareRiskTagCatalog(metadata),
			metadata,
		)
	}

	@Test
	fun `create rejects blank code`() {
		val ex = assertThrows(BizException::class.java) {
			service.create(payload(code = "  "), admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insert(any(), any())
	}

	@Test
	fun `create rejects duplicate`() {
		whenever(repo.findByCode("FALL")).thenReturn(
			CareRuleDef("FALL", "x", "SHEET", "RISK_FALL", 1, 100, "*", "[]"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.create(payload(code = "FALL"), admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `create inserts valid rule`() {
		whenever(repo.findByCode("FALL")).thenReturn(null)
		service.create(payload(code = "FALL"), admin())
		verify(repo).insert(any(), any())
	}

	@Test
	fun `create normalizes multi ward scope`() {
		whenever(repo.findByCode("FALL_WARD")).thenReturn(null)
		service.create(payload(code = "FALL_WARD", wardScope = " A , b ,A "), admin())
		org.mockito.kotlin.argumentCaptor<CareRuleDef>().apply {
			verify(repo).insert(capture(), any())
			assertEquals("A,b", firstValue.wardScope)
		}
	}

	@Test
	fun `delete missing throws`() {
		whenever(repo.findByCode("X")).thenReturn(null)
		val ex = assertThrows(BizException::class.java) { service.delete("X") }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	private fun payload(code: String, wardScope: String = "*") = CareRulePayload(
		code = code,
		name = "跌倒风险",
		sourceType = "SHEET",
		sourceCode = "RISK_FALL",
		enabled = 1,
		priority = 100,
		wardScope = wardScope,
		branchesJson = """[{"when":"Item.LEVEL.Value in [\"M\", \"H\"]","then":{"addTpl":"FALL_CARE","items":"*"}}]""",
	)

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
