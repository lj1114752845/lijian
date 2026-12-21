package com.ljq.nursing.modules.medteam.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.medteam.api.dto.CreateMedTeamRequest
import com.ljq.nursing.modules.medteam.api.dto.ReplaceMedTeamMembersRequest
import com.ljq.nursing.modules.medteam.infra.MedTeamJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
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
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * 医疗组：直接测 MedTeamService，不启 HTTP。
 * 回归：按病区过滤、dataScope 越权拒绝、创建/换人校验。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MedTeamServiceTest {

	@Mock
	lateinit var teams: MedTeamJdbcRepository

	@Mock
	lateinit var beds: BedJdbcRepository

	@Mock
	lateinit var users: UserJdbcRepository

	lateinit var service: MedTeamService

	private val nk1 = ward(1, "NK1W", "NK0101", "内科一病区", "NK")
	private val nk2 = ward(2, "NK2W", "NK0102", "内科二病区", "NK")
	private val fck1 = ward(3, "FCK1W", "FCK0101", "妇产科病区", "FCK")

	@BeforeEach
	fun setUp() {
		service = MedTeamService(teams, WardScope(beds), users)
	}

	@Test
	fun `list by wardCode only returns that ward`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		val codesCaptor = argumentCaptor<Collection<String>>()
		whenever(teams.findByWardCodes(codesCaptor.capture())).thenReturn(
			listOf(team(10, "T1", "一组", "NK0101")),
		)
		whenever(teams.memberCounts(any())).thenReturn(mapOf(10L to 2))

		val result = service.list(adminUser(), "NK0101")

		assertEquals(1, result.size)
		assertEquals("T1", result[0].code)
		assertEquals("NK0101", result[0].wardCode)
		assertEquals("内科一病区", result[0].wardName)
		assertEquals(2, result[0].memberCount)
		assertEquals(setOf("NK1W", "NK0101"), codesCaptor.firstValue.toSet())
		assertTrue("NK2W" !in codesCaptor.firstValue)
		assertTrue("FCK1W" !in codesCaptor.firstValue)
	}

	@Test
	fun `list ward outside data scope throws forbidden`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))

		val nurse = scopedUser(wards = listOf("NK1W"))
		val ex = assertThrows(BizException::class.java) {
			service.list(nurse, "FCK0101")
		}

		assertEquals("无权查看该病区医疗组", ex.message)
		verify(teams, never()).findByWardCodes(any())
	}

	@Test
	fun `list with empty data scope returns empty`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))

		val nurse = scopedUser(wards = emptyList())
		val result = service.list(nurse, "NK0101")

		assertTrue(result.isEmpty())
		verify(teams, never()).findByWardCodes(any())
	}

	@Test
	fun `list without wardCode respects data scope`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		val codesCaptor = argumentCaptor<Collection<String>>()
		whenever(teams.findByWardCodes(codesCaptor.capture())).thenReturn(emptyList())
		whenever(teams.memberCounts(any())).thenReturn(emptyMap())

		service.list(scopedUser(wards = listOf("NK1W")), null)

		assertEquals(setOf("NK1W", "NK0101"), codesCaptor.firstValue.toSet())
		assertTrue("NK2W" !in codesCaptor.firstValue)
		assertTrue("FCK1W" !in codesCaptor.firstValue)
	}

	@Test
	fun `create rejects ward outside data scope`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))

		val ex = assertThrows(BizException::class.java) {
			service.create(
				scopedUser(wards = listOf("NK1W")),
				CreateMedTeamRequest(code = "T_FCK", name = "妇产组", wardCode = "FCK0101"),
			)
		}

		assertEquals("无权操作该病区医疗组", ex.message)
		verify(teams, never()).insert(any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `create with allowed ward succeeds`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(teams.existsByCode("T_NK1")).thenReturn(false)
		whenever(
			teams.insert(
				code = eq("T_NK1"),
				name = eq("内科一组"),
				wardCode = eq("NK0101"),
				remark = isNull(),
				enabled = eq(1),
				actor = any(),
			),
		).thenReturn(99L)

		val id = service.create(
			scopedUser(wards = listOf("NK1W")),
			CreateMedTeamRequest(code = "T_NK1", name = "内科一组", wardCode = "NK1W"),
		)

		assertEquals(99L, id)
		verify(teams).insert(
			code = eq("T_NK1"),
			name = eq("内科一组"),
			wardCode = eq("NK0101"),
			remark = isNull(),
			enabled = eq(1),
			actor = check { assertEquals("NNK1W1", it.empNo) },
		)
	}

	@Test
	fun `replaceMembers success path`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(teams.findById(10L)).thenReturn(team(10, "T1", "一组", "NK0101"))
		whenever(users.findByIds(listOf(5L, 6L))).thenReturn(
			listOf(userRow(5, "D001", "张医生", status = 1), userRow(6, "N001", "李护士", status = 1)),
		)
		whenever(teams.userScopeCodesByUserIds(listOf(5L, 6L))).thenReturn(
			mapOf(5L to setOf("NK1W"), 6L to setOf("NK0101")),
		)

		service.replaceMembers(
			scopedUser(wards = listOf("NK1W")),
			10L,
			ReplaceMedTeamMembersRequest(userIds = listOf(5L, 6L, 5L)),
		)

		verify(teams).replaceMembers(
			eq(10L),
			eq(listOf(5L, 6L)),
			check { assertEquals("NNK1W1", it.empNo) },
		)
	}

	@Test
	fun `replaceMembers rejects user outside ward scope`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(teams.findById(10L)).thenReturn(team(10, "T1", "一组", "NK0101"))
		whenever(users.findByIds(listOf(5L))).thenReturn(listOf(userRow(5, "D002", "外院", status = 1)))
		whenever(teams.userScopeCodesByUserIds(listOf(5L))).thenReturn(mapOf(5L to setOf("FCK1W")))

		val ex = assertThrows(BizException::class.java) {
			service.replaceMembers(
				scopedUser(wards = listOf("NK1W")),
				10L,
				ReplaceMedTeamMembersRequest(userIds = listOf(5L)),
			)
		}

		assertEquals("只能拉入本病区范围内的医护人员", ex.message)
		verify(teams, never()).replaceMembers(any(), any(), any())
	}

	@Test
	fun `list accepts wardCode with different case`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(teams.findByWardCodes(any())).thenReturn(listOf(team(10, "T1", "一组", "NK0101")))
		whenever(teams.memberCounts(any())).thenReturn(mapOf(10L to 1))

		val result = service.list(scopedUser(listOf("NK1W")), "nk0101")

		assertEquals(1, result.size)
		assertEquals("T1", result[0].code)
	}

	@Test
	fun `allowedWards matches lowercase scope`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(teams.findByWardCodes(any())).thenReturn(emptyList())
		whenever(teams.memberCounts(any())).thenReturn(emptyMap())

		val result = service.list(scopedUser(listOf("nk1w")), "NK0101")

		assertEquals(0, result.size)
		verify(teams).findByWardCodes(check { codes ->
			assertEquals(setOf("NK1W", "NK0101"), codes.toSet())
		})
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

	private fun scopedUser(wards: List<String>) = LoginUser(
		id = 2,
		empNo = "NNK1W1",
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("medteam:view"),
		dataScope = DataScope(all = false, wards = wards, depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "内科一病区",
	)

	private fun ward(
		id: Long,
		code: String,
		his: String,
		name: String,
		parentCode: String,
	) = BedJdbcRepository.WardRow(
		id = id,
		code = code,
		hisCode = his,
		name = name,
		parentId = 10,
		parentCode = parentCode,
		parentName = parentCode,
	)

	private fun team(
		id: Long,
		code: String,
		name: String,
		wardCode: String,
	) = MedTeamJdbcRepository.TeamRow(
		id = id,
		code = code,
		name = name,
		wardCode = wardCode,
		enabled = 1,
		remark = null,
		createTime = null,
		createName = null,
		updateTime = null,
		updateName = null,
	)

	private fun userRow(
		id: Long,
		empNo: String,
		name: String,
		status: Int,
	) = UserJdbcRepository.UserRow(
		id = id,
		empNo = empNo,
		name = name,
		status = status,
		reserved = 0,
		accountRealm = "CLINICAL",
		defaultDeptId = null,
		defaultDeptName = null,
		lastLoginTime = null,
		createTime = null,
		createName = null,
		updateTime = null,
		updateName = null,
	)
}
