package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.OrgActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.user.infra.RbacJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.security.crypto.password.PasswordEncoder

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HisMasterDataSyncServiceTest {

	@Mock lateinit var depts: DeptJdbcRepository
	@Mock lateinit var users: UserJdbcRepository
	@Mock lateinit var rbac: RbacJdbcRepository
	@Mock lateinit var passwordEncoder: PasswordEncoder

	private val mapper = ObjectMapper()
	private lateinit var service: HisMasterDataSyncService

	@BeforeEach
	fun setUp() {
		service = HisMasterDataSyncService(depts, users, rbac, passwordEncoder, mapper)
		whenever(passwordEncoder.encode(any())).thenAnswer { "HASH:" + it.arguments[0] }
		whenever(rbac.findAllRoles()).thenReturn(
			listOf(
				role(1, "NURSE"),
				role(2, "DOCTOR"),
				role(3, "HEAD_NURSE"),
			),
		)
		whenever(depts.findBySyncCodes(any())).thenReturn(emptyList())
		whenever(users.findByEmpNos(any())).thenReturn(emptyList())
		whenever(users.upsertHis(any(), any(), any())).thenAnswer { invocation ->
			val inserts = invocation.getArgument<Collection<UserJdbcRepository.HisInsert>>(0)
			val updates = invocation.getArgument<Collection<UserJdbcRepository.HisProfileUpdate>>(1)
			buildMap {
				inserts.forEachIndexed { index, row -> put(row.empNo.uppercase(), 100L + index) }
				updates.forEach { row -> put(row.empNo.uppercase(), row.id) }
			}
		}
	}

	@Test
	fun `default password is empNo at 0315`() {
		assertEquals("N2001@0315", service.defaultPassword("N2001"))
	}

	@Test
	fun `dict DEPT upserts by his code`() {
		val body = mapOf(
			"dictType" to "DEPT",
			"syncMode" to "INCREMENTAL",
			"items" to listOf(
				mapOf("code" to "DEPT_CV", "name" to "心血管内科", "enabled" to true, "sortNo" to 1),
			),
		)

		val summary = service.applyDictSync(mapper.valueToTree(body))

		assertEquals(1, summary.created)
		val rows = argumentCaptor<Collection<DeptJdbcRepository.HisUpsert>>()
		verify(depts).upsertHis(rows.capture(), any())
		assertEquals("DEPT_CV", rows.firstValue.single().code)
		assertEquals("DEPT_CV", rows.firstValue.single().hisCode)
		assertEquals("心血管内科", rows.firstValue.single().name)
		assertEquals("DEPT", rows.firstValue.single().type)
		assertEquals(1, rows.firstValue.single().enabled)
		verify(depts, never()).insertHis(any(), any(), any(), any(), anyOrNull(), any(), any(), any())
		verify(depts, never()).updateHis(any(), any(), any(), any(), anyOrNull(), any(), any(), any())
	}

	@Test
	fun `dict batch queries once and resolves ward parent in memory`() {
		val parent = deptRow(9, "DEPT_PARENT", "DEPT_PARENT", type = "DEPT")
		whenever(depts.findBySyncCodes(any())).thenReturn(listOf(parent))

		val body = mapOf(
			"dictType" to "WARD",
			"items" to listOf(
				mapOf("code" to "WARD_A", "name" to "甲病区", "parentCode" to "DEPT_PARENT"),
				mapOf("code" to "WARD_B", "name" to "乙病区", "parentCode" to "DEPT_PARENT"),
			),
		)

		val summary = service.applyDictSync(mapper.valueToTree(body))

		assertEquals(2, summary.created)
		verify(depts, times(1)).findBySyncCodes(
			check { codes -> assertEquals(setOf("WARD_A", "WARD_B", "DEPT_PARENT"), codes.toSet()) },
		)
		val rows = argumentCaptor<Collection<DeptJdbcRepository.HisUpsert>>()
		verify(depts, times(1)).upsertHis(rows.capture(), any())
		assertEquals(listOf(9L, 9L), rows.firstValue.map { it.parentId })
		verify(depts, never()).findByHisCode(any())
		verify(depts, never()).findByCode(any())
	}

	@Test
	fun `dict existing his code is updated and duplicate input keeps last value`() {
		whenever(depts.findBySyncCodes(any())).thenReturn(
			listOf(deptRow(7, "INTERNAL_D1", "D1", type = "DEPT")),
		)
		val body = mapOf(
			"dictType" to "DEPT",
			"items" to listOf(
				mapOf("code" to "D1", "name" to "旧名称"),
				mapOf("code" to "d1", "name" to "新名称", "enabled" to false),
			),
		)

		val summary = service.applyDictSync(mapper.valueToTree(body))

		assertEquals(0, summary.created)
		assertEquals(2, summary.updated)
		val rows = argumentCaptor<Collection<DeptJdbcRepository.HisUpsert>>()
		verify(depts).upsertHis(rows.capture(), any())
		assertEquals(1, rows.firstValue.size)
		assertEquals("新名称", rows.firstValue.single().name)
		assertEquals(0, rows.firstValue.single().enabled)
	}

	@Test
	fun `dict FULL disables only when nonempty codes were seen`() {
		val body = mapOf(
			"dictType" to "DEPT",
			"syncMode" to "FULL",
			"items" to listOf(
				mapOf("code" to "", "name" to "忽略"),
				mapOf("code" to "D1", "name" to "内科"),
			),
		)

		service.applyDictSync(mapper.valueToTree(body))

		verify(depts).disableHisMissing(eq("DEPT"), check { assertEquals(setOf("D1"), it.toSet()) }, any())
	}

	@Test
	fun `employee create uses default password HIS source role and ward scope`() {
		val ward = deptRow(5, "WARD_3A", "WARD_3A", type = "WARD")
		whenever(depts.findBySyncCodes(any())).thenReturn(listOf(ward))
		val body = mapOf(
			"syncMode" to "INCREMENTAL",
			"items" to listOf(
				mapOf(
					"staffId" to "N2001",
					"staffName" to "赵护士",
					"staffType" to "NURSE",
					"wardCode" to "WARD_3A",
					"enabled" to true,
				),
			),
		)

		val summary = service.applyEmployeeSync(mapper.valueToTree(body))

		assertEquals(1, summary.created)
		verify(passwordEncoder).encode("N2001@0315")
		val inserts = argumentCaptor<Collection<UserJdbcRepository.HisInsert>>()
		verify(users).upsertHis(inserts.capture(), check { assertTrue(it.isEmpty()) }, any())
		val inserted = inserts.firstValue.single()
		assertEquals("N2001", inserted.empNo)
		assertEquals("HASH:N2001@0315", inserted.passwordHash)
		assertEquals(5L, inserted.defaultDeptId)
		assertEquals(1, inserted.status)
		verify(users).replaceRolesBatch(eq(mapOf(100L to 1L)), any())
		verify(users).replaceWardScopesBatch(eq(mapOf(100L to "WARD_3A")), any())
		verify(users, never()).insertHis(any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any())
	}

	@Test
	fun `employee batch queries and writes once for multiple staff`() {
		whenever(depts.findBySyncCodes(any())).thenReturn(
			listOf(
				deptRow(5, "WARD_1", "WARD_1", type = "WARD"),
				deptRow(6, "DEPT_1", "DEPT_1", type = "DEPT"),
			),
		)
		val body = mapOf(
			"items" to listOf(
				mapOf("staffId" to "N1", "staffName" to "护士一", "staffType" to "NURSE", "wardCode" to "WARD_1"),
				mapOf("staffId" to "D1", "staffName" to "医生一", "staffType" to "DOCTOR", "deptCode" to "DEPT_1"),
				mapOf("staffId" to "", "staffName" to "空工号", "staffType" to "NURSE"),
				mapOf("staffId" to "H1", "staffName" to "护士长", "staffType" to "HEAD_NURSE"),
			),
		)

		val summary = service.applyEmployeeSync(mapper.valueToTree(body))

		assertEquals(3, summary.created)
		assertEquals(1, summary.skipped)
		verify(depts, times(1)).findBySyncCodes(check { assertEquals(setOf("WARD_1", "DEPT_1"), it.toSet()) })
		verify(users, times(1)).findByEmpNos(check { assertEquals(listOf("N1", "D1", "H1"), it) })
		val inserts = argumentCaptor<Collection<UserJdbcRepository.HisInsert>>()
		verify(users, times(1)).upsertHis(inserts.capture(), check { assertTrue(it.isEmpty()) }, any())
		assertEquals(listOf(5L, 6L, null), inserts.firstValue.map { it.defaultDeptId })
		assertEquals(3, inserts.firstValue.size)
		verify(passwordEncoder, times(3)).encode(any())
		verify(users, times(1)).replaceRolesBatch(
			eq(mapOf(100L to 1L, 101L to 2L, 102L to 3L)),
			any(),
		)
		verify(users, times(1)).replaceWardScopesBatch(eq(mapOf(100L to "WARD_1")), any())
		verify(users, never()).findByEmpNo(any())
		verify(users, never()).updateHisProfile(any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any())
	}

	@Test
	fun `employee existing HIS profile updates without rewriting password`() {
		whenever(users.findByEmpNos(any())).thenReturn(
			listOf(userRow(7, "N2001", defaultDeptId = 2, source = "HIS", accountRealm = "CLINICAL")),
		)
		whenever(depts.findBySyncCodes(any())).thenReturn(
			listOf(deptRow(5, "DEPT_1", "DEPT_1", type = "DEPT")),
		)
		val body = mapOf(
			"items" to listOf(
				mapOf(
					"staffId" to "N2001",
					"staffName" to "HIS赵",
					"staffType" to "NURSE",
					"deptCode" to "DEPT_1",
					"enabled" to false,
				),
			),
		)

		val summary = service.applyEmployeeSync(mapper.valueToTree(body))

		assertEquals(1, summary.updated)
		val updates = argumentCaptor<Collection<UserJdbcRepository.HisProfileUpdate>>()
		verify(users).upsertHis(check { assertTrue(it.isEmpty()) }, updates.capture(), any())
		assertEquals(7L, updates.firstValue.single().id)
		assertEquals(5L, updates.firstValue.single().defaultDeptId)
		assertEquals(0, updates.firstValue.single().status)
		verify(passwordEncoder, never()).encode(any())
		verify(users).replaceRolesBatch(eq(mapOf(7L to 1L)), any())
		verify(users).replaceWardScopesBatch(eq(emptyMap()), any())
	}

	@Test
	fun `employee missing scope and missing role preserve existing relations`() {
		whenever(users.findByEmpNos(any())).thenReturn(
			listOf(userRow(7, "N2001", defaultDeptId = 2, source = "HIS", accountRealm = "CLINICAL")),
		)
		whenever(rbac.findAllRoles()).thenReturn(emptyList())
		val body = mapOf(
			"items" to listOf(
				mapOf("staffId" to "N2001", "staffName" to "赵护士", "staffType" to "NURSE"),
			),
		)

		service.applyEmployeeSync(mapper.valueToTree(body))

		val updates = argumentCaptor<Collection<UserJdbcRepository.HisProfileUpdate>>()
		verify(users).upsertHis(check { assertTrue(it.isEmpty()) }, updates.capture(), any())
		assertEquals(2L, updates.firstValue.single().defaultDeptId)
		verify(users).replaceRolesBatch(eq(emptyMap()), any())
		verify(users).replaceWardScopesBatch(eq(emptyMap()), any())
	}

	@Test
	fun `frequency dict is skipped`() {
		val body = mapOf("dictType" to "FREQUENCY", "items" to emptyList<Any>())
		val summary = service.applyDictSync(mapper.valueToTree(body))
		assertEquals(1, summary.skipped)
		verify(depts, never()).upsertHis(any(), any())
	}

	@Test
	fun `LOCAL empNo collision is skipped without status overwrite`() {
		whenever(users.findByEmpNos(any())).thenReturn(
			listOf(userRow(7, "N2001", source = "LOCAL", accountRealm = "CLINICAL")),
		)
		val body = mapOf(
			"items" to listOf(
				mapOf("staffId" to "N2001", "staffName" to "HIS赵", "staffType" to "NURSE", "enabled" to false),
			),
		)

		val summary = service.applyEmployeeSync(mapper.valueToTree(body))

		assertEquals(1, summary.skipped)
		val inserts = argumentCaptor<Collection<UserJdbcRepository.HisInsert>>()
		val updates = argumentCaptor<Collection<UserJdbcRepository.HisProfileUpdate>>()
		verify(users).upsertHis(inserts.capture(), updates.capture(), any())
		assertTrue(inserts.firstValue.isEmpty())
		assertTrue(updates.firstValue.isEmpty())
		verify(users, never()).updateHisProfile(any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any())
	}

	@Test
	fun `reserved and non-clinical accounts are not overwritten`() {
		whenever(users.findByEmpNos(any())).thenReturn(
			listOf(
				userRow(7, "ADMIN", reserved = 1, source = "HIS", accountRealm = "CLINICAL"),
				userRow(8, "Q1", source = "HIS", accountRealm = "PLAT"),
			),
		)
		val body = mapOf(
			"items" to listOf(
				mapOf("staffId" to "ADMIN", "staffName" to "HIS管理员", "staffType" to "DOCTOR"),
				mapOf("staffId" to "Q1", "staffName" to "平台账号", "staffType" to "DOCTOR"),
			),
		)

		val summary = service.applyEmployeeSync(mapper.valueToTree(body))

		assertEquals(2, summary.skipped)
		verify(users, never()).insertHis(any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any())
		verify(users, never()).updateHisProfile(any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any())
	}

	@Test
	fun `unknown or missing staffType is rejected not defaulted NURSE`() {
		for (item in listOf(
			mapOf("staffId" to "N9", "staffName" to "未知", "staffType" to "PHARMACIST"),
			mapOf("staffId" to "N9", "staffName" to "未知"),
		)) {
			val body = mapOf("items" to listOf(item))
			val ex = assertThrows(BizException::class.java) {
				service.applyEmployeeSync(mapper.valueToTree(body))
			}
			assertTrue(ex.message!!.contains("staffType"), ex.message)
		}
		verify(users, never()).upsertHis(any(), any(), any())
	}

	@Test
	fun `employee FULL keeps every nonempty incoming staff id`() {
		whenever(users.findByEmpNos(any())).thenReturn(
			listOf(userRow(7, "LOCAL1", source = "LOCAL", accountRealm = "CLINICAL")),
		)
		val body = mapOf(
			"syncMode" to "FULL",
			"items" to listOf(
				mapOf("staffId" to "N1", "staffName" to "护士", "staffType" to "NURSE"),
				mapOf("staffId" to "", "staffName" to "空工号", "staffType" to "NURSE"),
				mapOf("staffId" to "LOCAL1", "staffName" to "本地", "staffType" to "NURSE"),
			),
		)

		service.applyEmployeeSync(mapper.valueToTree(body))

		verify(users).disableHisMissing(check { assertEquals(setOf("N1", "LOCAL1"), it.toSet()) }, any())
	}

	@Test
	fun `audit actor time is not frozen at service construction`() {
		val body = mapOf(
			"dictType" to "DEPT",
			"items" to listOf(mapOf("code" to "D1", "name" to "科室", "enabled" to true)),
		)
		val node = mapper.valueToTree<com.fasterxml.jackson.databind.JsonNode>(body)

		service.applyDictSync(node)
		Thread.sleep(1100)
		service.applyDictSync(node)

		val actors = argumentCaptor<AuditActor>()
		verify(depts, times(2)).upsertHis(any(), actors.capture())
		assertTrue(actors.allValues[1].at.isAfter(actors.allValues[0].at))
	}

	@Test
	fun `apply routes STAFF_REGISTERED`() {
		val result = service.apply(
			IntegrationCategories.ORG,
			OrgActions.STAFF_REGISTERED,
			mapOf(
				"items" to listOf(mapOf("staffId" to "D1", "staffName" to "医", "staffType" to "DOCTOR")),
			),
		)
		assertEquals(1, result?.created)
		assertEquals(0, result?.disabled)
	}

	private fun role(id: Long, code: String) = RbacJdbcRepository.RoleRow(
		id = id, code = code, name = code, domain = "CLINICAL", enabled = 1, reserved = 0,
		sortOrder = id.toInt(), remark = null, createTime = null, createName = null,
		updateTime = null, updateName = null,
	)

	private fun deptRow(
		id: Long,
		code: String,
		hisCode: String,
		type: String,
	) = DeptJdbcRepository.DeptRow(
		id = id, code = code, hisCode = hisCode, name = code, type = type, parentId = null,
		enabled = 1, sortOrder = 1, remark = null, createTime = null, createBy = null,
		createName = null, updateTime = null, updateBy = null, updateName = null, source = "HIS",
	)

	private fun userRow(
		id: Long,
		empNo: String,
		defaultDeptId: Long? = null,
		reserved: Int = 0,
		source: String,
		accountRealm: String,
	) = UserJdbcRepository.UserRow(
		id = id, empNo = empNo, name = empNo, status = 1, reserved = reserved,
		accountRealm = accountRealm, defaultDeptId = defaultDeptId, defaultDeptName = null,
		lastLoginTime = null, createTime = null, createName = null, updateTime = null,
		updateName = null, source = source,
	)
}
