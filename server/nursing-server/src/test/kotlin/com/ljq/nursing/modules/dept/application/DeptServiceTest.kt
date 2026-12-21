package com.ljq.nursing.modules.dept.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.api.dto.CreateDeptRequest
import com.ljq.nursing.modules.dept.api.dto.UpdateDeptRequest
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.dao.DataAccessResourceFailureException
import java.sql.SQLException
import java.time.Instant

/**
 * 科室树校验：DEPT 无上级、WARD 必须挂 DEPT；直接测 DeptService。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeptServiceTest {

	@Mock
	lateinit var depts: DeptJdbcRepository

	lateinit var service: DeptService

	@BeforeEach
	fun setUp() {
		service = DeptService(depts)
	}

	@Test
	fun `create DEPT with parentId is rejected`() {
		whenever(depts.existsByCode("NK")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateDeptRequest(code = "NK", name = "内科", type = "DEPT", parentId = 10),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("科室不允许选择上级科室", ex.message)
		verify(depts, never()).insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `create WARD without parentId is rejected`() {
		whenever(depts.existsByCode("NK1W")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateDeptRequest(code = "NK1W", name = "内科一病区", type = "WARD", parentId = null),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("病区必须选择上级科室", ex.message)
		verify(depts, never()).insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `create DEPT succeeds`() {
		whenever(depts.existsByCode("NK")).thenReturn(false)
		whenever(
			depts.insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any()),
		).thenReturn(11L)

		val id = service.create(
			CreateDeptRequest(code = "NK", name = "内科", type = "DEPT", parentId = null, sortOrder = 1),
			adminUser(),
		)

		assertEquals(11L, id)
		verify(depts).insert(
			eq("NK"),
			eq(null),
			eq("内科"),
			eq("DEPT"),
			eq(null),
			eq(1),
			eq(null),
			any(),
		)
	}

	@Test
	fun `create WARD with DEPT parent succeeds`() {
		whenever(depts.existsByCode("NK1W")).thenReturn(false)
		whenever(depts.existsByHisCode("NK0101", null)).thenReturn(false)
		whenever(depts.findById(10)).thenReturn(deptRow(10, "NK", "内科", "DEPT", parentId = null))
		whenever(
			depts.insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any()),
		).thenReturn(21L)

		val id = service.create(
			CreateDeptRequest(
				code = "NK1W",
				hisCode = "NK0101",
				name = "内科一病区",
				type = "WARD",
				parentId = 10,
			),
			adminUser(),
		)

		assertEquals(21L, id)
		verify(depts).insert(
			eq("NK1W"),
			eq("NK0101"),
			eq("内科一病区"),
			eq("WARD"),
			eq(10L),
			eq(0),
			eq(null),
			any(),
		)
	}

	@Test
	fun `create WARD rejects when parent does not exist`() {
		whenever(depts.existsByCode("NK1W")).thenReturn(false)
		whenever(depts.findById(99)).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateDeptRequest(code = "NK1W", name = "内科一病区", type = "WARD", parentId = 99),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("上级科室不存在", ex.message)
		verify(depts, never()).insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `create WARD rejects when parent is not DEPT`() {
		whenever(depts.existsByCode("NK2W")).thenReturn(false)
		whenever(depts.findById(21)).thenReturn(deptRow(21, "NK1W", "内科一病区", "WARD", parentId = 10))

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateDeptRequest(code = "NK2W", name = "内科二病区", type = "WARD", parentId = 21),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("上级只能是科室（DEPT）", ex.message)
		verify(depts, never()).insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `create rejects duplicate code`() {
		whenever(depts.existsByCode("NK")).thenReturn(true)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateDeptRequest(code = "NK", name = "内科", type = "DEPT"),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("科室编码已存在", ex.message)
		verify(depts, never()).insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `create rejects invalid type`() {
		whenever(depts.existsByCode("X")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateDeptRequest(code = "X", name = "未知", type = "TEAM"),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("科室类型不正确", ex.message)
	}

	@Test
	fun `update WARD succeeds with valid DEPT parent`() {
		whenever(depts.findById(21)).thenReturn(deptRow(21, "NK1W", "内科一病区", "WARD", parentId = 10))
		whenever(depts.findById(11)).thenReturn(deptRow(11, "WK", "外科", "DEPT", parentId = null))
		whenever(depts.findParentId(11)).thenReturn(null)

		service.update(
			21,
			UpdateDeptRequest(name = "内科一病区改", parentId = 11, sortOrder = 2, remark = "备注"),
			adminUser(),
		)

		verify(depts).update(
			eq(21L),
			eq(null),
			eq("内科一病区改"),
			eq(11L),
			eq(2),
			eq("备注"),
			any(),
		)
	}

	@Test
	fun `update DEPT with parentId is rejected`() {
		whenever(depts.findById(10)).thenReturn(deptRow(10, "NK", "内科", "DEPT", parentId = null))

		val ex = assertThrows(BizException::class.java) {
			service.update(
				10,
				UpdateDeptRequest(name = "内科", parentId = 11),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("科室不允许选择上级科室", ex.message)
		verify(depts, never()).update(any(), anyOrNull(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `update rejects missing dept`() {
		whenever(depts.findById(404)).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.update(404, UpdateDeptRequest(name = "不存在"), adminUser())
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("科室不存在", ex.message)
	}

	@Test
	fun `update rejects parent cycle when parent chain points back`() {
		// 正常类型校验：上级是 DEPT；但库中脏数据使 DEPT.parent 指回本病区 → 成环
		whenever(depts.findById(21)).thenReturn(deptRow(21, "NK1W", "内科一病区", "WARD", parentId = 10))
		whenever(depts.findById(10)).thenReturn(deptRow(10, "NK", "内科", "DEPT", parentId = 21))
		whenever(depts.findParentId(10)).thenReturn(21)

		val ex = assertThrows(BizException::class.java) {
			service.update(
				21,
				UpdateDeptRequest(name = "内科一病区", parentId = 10),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("上级不能是自己或自己的下级", ex.message)
		verify(depts, never()).update(any(), anyOrNull(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `update DEPT succeeds without parent`() {
		whenever(depts.findById(10)).thenReturn(deptRow(10, "NK", "内科", "DEPT", parentId = null))
		whenever(depts.existsByHisCode("NK01", 10L)).thenReturn(false)

		service.update(
			10,
			UpdateDeptRequest(name = "内科改名", parentId = null, hisCode = "NK01"),
			adminUser(),
		)

		verify(depts).update(
			eq(10L),
			eq("NK01"),
			eq("内科改名"),
			eq(null),
			eq(0),
			eq(null),
			any(),
		)
	}

	@Test
	fun `listLookup maps enabled rows`() {
		whenever(depts.findEnabled()).thenReturn(
			listOf(deptRow(10, "NK", "内科", "DEPT", parentId = null)),
		)

		val list = service.listLookup()

		assertEquals(1, list.size)
		assertEquals(10L, list[0].id)
		assertEquals("NK", list[0].code)
		assertNull(list[0].parentId)
	}

	@Test
	fun `delete blocked when business soft refs exist`() {
		whenever(depts.findById(21)).thenReturn(deptRow(21, "NK1W", "内科一病区", "WARD", parentId = 10, hisCode = "NK0101"))
		whenever(depts.countChildren(21)).thenReturn(0)
		whenever(depts.userCounts()).thenReturn(emptyMap())
		whenever(depts.countScopeRefs("NK1W")).thenReturn(0)
		whenever(depts.countBusinessRefs(eq("WARD"), any())).thenReturn(3)

		val ex = assertThrows(BizException::class.java) {
			service.delete(21)
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("业务数据"))
		verify(depts, never()).delete(any())
	}

	@Test
	fun `delete stops when business reference lookup fails`() {
		whenever(depts.findById(21)).thenReturn(deptRow(21, "NK1W", "内科一病区", "WARD", parentId = 10))
		whenever(depts.countChildren(21)).thenReturn(0)
		whenever(depts.userCounts()).thenReturn(emptyMap())
		whenever(depts.countScopeRefs("NK1W")).thenReturn(0)
		val failure = DataAccessResourceFailureException("database unavailable", SQLException("connection closed"))
		whenever(depts.countBusinessRefs(eq("WARD"), any())).thenThrow(failure)

		val ex = assertThrows(DataAccessResourceFailureException::class.java) {
			service.delete(21)
		}

		assertSame(failure, ex)
		verify(depts, never()).delete(any())
	}

	@Test
	fun `create rejects duplicate his_code`() {
		whenever(depts.existsByCode("NK1W")).thenReturn(false)
		whenever(depts.existsByHisCode("NK0101", null)).thenReturn(true)
		whenever(depts.findById(10)).thenReturn(deptRow(10, "NK", "内科", "DEPT", parentId = null))

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateDeptRequest(code = "NK1W", name = "内科一", type = "WARD", parentId = 10, hisCode = "NK0101"),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("HIS 编码已存在", ex.message)
		verify(depts, never()).insert(any(), anyOrNull(), any(), any(), anyOrNull(), any(), anyOrNull(), any())
	}

	private fun adminUser() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun deptRow(
		id: Long,
		code: String,
		name: String,
		type: String,
		parentId: Long?,
		hisCode: String? = null,
	) = DeptJdbcRepository.DeptRow(
		id = id,
		code = code,
		hisCode = hisCode,
		name = name,
		type = type,
		parentId = parentId,
		enabled = 1,
		sortOrder = 0,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "Admin",
		createName = "超管",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
