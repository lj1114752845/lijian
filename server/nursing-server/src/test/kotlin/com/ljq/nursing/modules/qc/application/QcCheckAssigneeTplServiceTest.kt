package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckAssigneeTplItemRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckAssigneeTplRequest
import com.ljq.nursing.modules.qc.infra.QcCheckAssigneeTplJdbcRepository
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
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcCheckAssigneeTplServiceTest {

	@Mock
	lateinit var repo: QcCheckAssigneeTplJdbcRepository

	@Mock
	lateinit var depts: DeptJdbcRepository

	lateinit var service: QcCheckAssigneeTplService

	@BeforeEach
	fun setUp() {
		service = QcCheckAssigneeTplService(repo, depts)
	}

	@Test
	fun `create rejects duplicate ward`() {
		stubWard("W1")
		val ex = assertThrows(BizException::class.java) {
			service.create(
				admin(),
				SaveQcCheckAssigneeTplRequest(
					name = "全院卫生",
					items = listOf(
						SaveQcCheckAssigneeTplItemRequest("W1", "N01", "甲"),
						SaveQcCheckAssigneeTplItemRequest("w1", "N02", "乙"),
					),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `create inserts header and items`() {
		stubWard("W1")
		stubWard("W2")
		whenever(repo.findByName("全院卫生")).thenReturn(null)
		whenever(repo.insert(any(), anyOrNull(), any())).thenReturn(5L)

		val id = service.create(
			admin(),
			SaveQcCheckAssigneeTplRequest(
				name = "全院卫生",
				items = listOf(
					SaveQcCheckAssigneeTplItemRequest("W1", "N01", "甲"),
					SaveQcCheckAssigneeTplItemRequest("W2", "N02", "乙"),
				),
			),
		)
		assertEquals(5L, id)
		verify(repo).deleteItems(5L)
		verify(repo).insertItem(eq(5L), eq("W1"), eq("N01"), eq("甲"), any(), any())
		verify(repo).insertItem(eq(5L), eq("W2"), eq("N02"), eq("乙"), any(), any())
	}

	private fun admin() = LoginUser(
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

	private fun stubWard(code: String) {
		whenever(depts.findByCode(code)).thenReturn(
			DeptJdbcRepository.DeptRow(
				id = code.hashCode().toLong().and(0x7fff),
				code = code,
				hisCode = null,
				name = "病区$code",
				type = "WARD",
				parentId = 1L,
				enabled = 1,
				sortOrder = 0,
				remark = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)
	}
}
