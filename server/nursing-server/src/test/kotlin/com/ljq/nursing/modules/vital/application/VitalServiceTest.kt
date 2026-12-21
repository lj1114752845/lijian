package com.ljq.nursing.modules.vital.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.vital.api.dto.CreateVitalRequest
import com.ljq.nursing.modules.vital.api.dto.UpsertVitalDayRequest
import com.ljq.nursing.modules.vital.api.dto.VitalDayValueDto
import com.ljq.nursing.modules.vital.api.dto.VitalSignItemVo
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.vital.infra.VitalJdbcRepository
import com.ljq.nursing.modules.vital.infra.VitalRecordJdbcRepository
import com.ljq.nursing.modules.vital.application.write.VitalSnapshotCodec
import com.ljq.nursing.modules.vital.application.write.VitalWriteService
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
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VitalServiceTest {

	@Mock lateinit var vitals: VitalJdbcRepository
	@Mock lateinit var vitalRecords: VitalRecordJdbcRepository
	@Mock lateinit var allergyRepo: AllergyJdbcRepository
	@Mock lateinit var beds: BedJdbcRepository
	@Mock lateinit var dayItemCatalog: VitalDayItemService
	@Mock lateinit var signItemCatalog: VitalSignItemService
	@Mock lateinit var metadata: MetadataJdbcRepository
	@Mock lateinit var sysConfig: SysConfigService
	@Mock lateinit var ioPull: IoSheetPullService
	@Mock lateinit var realtime: RealtimePublisher

	lateinit var service: VitalService
	lateinit var writeService: VitalWriteService

	private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

	@BeforeEach
	fun setUp() {
		val wardScope = WardDataScope(beds)
		val query = com.ljq.nursing.modules.vital.application.query.TempSheetQuerySupport(
			vitals, vitalRecords, allergyRepo, wardScope, dayItemCatalog, signItemCatalog, metadata, sysConfig,
		)
		service = VitalService(
			allergyRepo, wardScope, dayItemCatalog, signItemCatalog, ioPull, query,
		)
		writeService = VitalWriteService(
			vitals, vitalRecords, service, dayItemCatalog, signItemCatalog, metadata, sysConfig, realtime,
		)
		whenever(ioPull.summarizeDays(any(), any())).thenReturn(emptyMap())
		whenever(allergyRepo.findVisitByCureNo("C1")).thenReturn(
			AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "C1", "W1"),
		)
		whenever(vitals.listItemsInRange(any(), any(), any())).thenReturn(emptyList())
		whenever(dayItemCatalog.enabledCodes()).thenReturn(VitalDayItemService.DEFAULTS.map { it.code }.toSet())
		whenever(dayItemCatalog.enabledByCode()).thenReturn(VitalDayItemService.DEFAULTS.associateBy { it.code })
		whenever(dayItemCatalog.listEnabled()).thenReturn(VitalDayItemService.DEFAULTS)
		whenever(signItemCatalog.enabledChartByCode()).thenReturn(
			VitalSignItemService.DEFAULTS.filter { it.kind == VitalSignItemService.KIND_CHART }.associateBy { it.code },
		)
		whenever(signItemCatalog.enabledExtraByCode()).thenReturn(emptyMap())
		whenever(signItemCatalog.enabledExtraCodes()).thenReturn(emptySet())
		whenever(signItemCatalog.listEnabled()).thenReturn(VitalSignItemService.DEFAULTS)
		whenever(
			sysConfig.getInt(
				SysConfigGroups.VITAL,
				SysConfigKeys.EDIT_WINDOW_HOURS,
				VitalPolicyMeta.DEFAULT_EDIT_WINDOW_HOURS,
			),
		).thenReturn(VitalPolicyMeta.DEFAULT_EDIT_WINDOW_HOURS)
	}

	@Test
	fun `createVital writes items including bp in same group`() {
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("I1")
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(
				item("I1", time, "temp", "36.5", "37.0", "axillary", groupId = "G1"),
				item("I2", time, "pulse", "78", groupId = "G1"),
				item("I3", time, "bp", "120", "80", groupId = "G1"),
			),
		)
		val vo = writeService.createVital(
			admin(),
			CreateVitalRequest(
				cureNo = "C1",
				recordTime = time,
				temperature = BigDecimal("36.5"),
				temperature2 = BigDecimal("37.0"),
				tempRoute = "axillary",
				pulse = 78,
				sbp = 120,
				dbp = 80,
			),
		)
		assertEquals(BigDecimal("36.5"), vo.temperature)
		assertEquals(BigDecimal("37.0"), vo.temperature2)
		assertEquals(78, vo.pulse)
		assertEquals(120, vo.sbp)
		assertEquals(80, vo.dbp)
		assertTrue(!vo.groupId.isNullOrBlank())
		verify(vitals).insertItem(
			any(), eq("bp"),
			eq("120"), eq("80"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `createVital rejects out of range temperature`() {
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		val ex = assertThrows(BizException::class.java) {
			writeService.createVital(
				admin(),
				CreateVitalRequest(cureNo = "C1", recordTime = time, temperature = BigDecimal("50")),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(vitals, never()).insertItem(
			any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `createVital rejects when no vital data entered`() {
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		val ex = assertThrows(BizException::class.java) {
			writeService.createVital(
				admin(),
				CreateVitalRequest(cureNo = "C1", recordTime = time, slotStatus = "none", tempRoute = "axillary"),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("至少录入一项体征"))
		verify(vitals, never()).insertItem(
			any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `createVital accepts non-none status without numeric values`() {
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("I1")
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(item("I1", time, "status", "refused", groupId = "G1")),
		)
		val vo = writeService.createVital(
			admin(),
			CreateVitalRequest(cureNo = "C1", recordTime = time, slotStatus = "refused"),
		)
		assertEquals("refused", vo.slotStatus)
		verify(vitals).insertItem(
			any(), eq("status"),
			eq("refused"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `createVital rejects outside edit window`() {
		val time = Instant.now().minus(13, ChronoUnit.HOURS)
		val ex = assertThrows(BizException::class.java) {
			writeService.createVital(
				admin(),
				CreateVitalRequest(cureNo = "C1", recordTime = time, temperature = BigDecimal("36.5")),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("超出修改时限"))
		verify(vitals, never()).insertItem(
			any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `getWeek missing visit`() {
		whenever(allergyRepo.findVisitByCureNo("MISSING")).thenReturn(null)
		val ex = assertThrows(BizException::class.java) {
			service.getWeek(admin(), "MISSING", LocalDate.of(2026, 9, 21))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `getWeek forbidden outside ward scope`() {
		val limited = LoginUser(
			id = 2, empNo = "N1", name = "护士", reserved = false, roles = listOf("NURSE"),
			permissions = emptyList(),
			dataScope = DataScope(all = false, wards = listOf("OTHER"), depts = emptyList()),
			defaultDeptId = null, defaultDeptName = null,
		)
		whenever(beds.findEnabledWards()).thenReturn(emptyList())
		val ex = assertThrows(BizException::class.java) {
			service.getWeek(limited, "C1", LocalDate.of(2026, 9, 21))
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `getWeek delegates to procedure loader and exposes edit window`() {
		val start = LocalDate.of(2026, 9, 21)
		val week = com.ljq.nursing.modules.vital.api.dto.TempSheetWeekVo(
			header = com.ljq.nursing.modules.vital.api.dto.TempSheetHeaderVo(
				hospitalName = "立健示范医院",
				patientName = "张三",
			),
			days = listOf(
				com.ljq.nursing.modules.vital.api.dto.TempSheetDayVo(
					date = "2026-09-21",
					hospitalDay = 1,
					slots = listOf(
						com.ljq.nursing.modules.vital.api.dto.TempSheetSlotVo(
							hour = 8,
							temperature = BigDecimal("36.5"),
						),
					),
				),
			),
			events = listOf(
				com.ljq.nursing.modules.vital.api.dto.TempSheetEventVo(
					date = "2026-09-21",
					hour = 10,
					text = "入院……",
				),
			),
			weekStart = "2026-09-21",
		)
		whenever(vitals.loadTempSheetWeek("C1", start)).thenReturn(week)
		whenever(vitals.listItemsInRange(eq("C1"), any(), any())).thenReturn(emptyList())

		val got = service.getWeek(admin(), "C1", start)
		assertEquals("2026-09-21", got.weekStart)
		assertEquals("张三", got.header.patientName)
		assertEquals(BigDecimal("36.5"), got.days[0].slots[0].temperature)
		assertTrue(got.events[0].text.contains("入院"))
		assertEquals(12, got.editWindowHours)
		assertTrue(got.editNotBefore.isNotBlank())
		assertEquals(2, got.bpTimesPerDay)
		assertEquals(listOf(0, 12), got.bpHours)
	}

	@Test
	fun `getWeek keeps every group in same cell instead of merging`() {
		val start = LocalDate.of(2026, 9, 24)
		val day = LocalDate.of(2026, 9, 26)
		whenever(vitals.loadTempSheetWeek("C1", start)).thenReturn(
			com.ljq.nursing.modules.vital.api.dto.TempSheetWeekVo(
				header = com.ljq.nursing.modules.vital.api.dto.TempSheetHeaderVo(
					patientName = "演示患者",
				),
				days = listOf(
					com.ljq.nursing.modules.vital.api.dto.TempSheetDayVo(
						date = day.toString(),
						hospitalDay = 3,
						postOpDay = 1,
						stool = "0",
						slots = listOf(
							com.ljq.nursing.modules.vital.api.dto.TempSheetSlotVo(
								hour = 6,
								temperature = BigDecimal("36.2"),
								pulse = 70,
								respiration = 18,
							),
							com.ljq.nursing.modules.vital.api.dto.TempSheetSlotVo(
								hour = 6,
								painScore = BigDecimal("4"),
							),
							com.ljq.nursing.modules.vital.api.dto.TempSheetSlotVo(
								hour = 14,
								status = "refused",
							),
						),
					),
				),
				events = emptyList(),
				weekStart = start.toString(),
			),
		)
		val t6 = day.atTime(6, 0).atZone(zone).toInstant()
		val t6b = day.atTime(6, 5).atZone(zone).toInstant()
		whenever(vitals.listItemsInRange(eq("C1"), any(), any())).thenReturn(
			listOf(
				item("T1", t6, "temp", "36.2", groupId = "G1"),
				item("P1", t6, "pulse", "70", groupId = "G1"),
				// 同档稍后只写了疼痛，旧逻辑「整组最新」会冲掉温脉
				item("N1", t6b, "pain", "4", groupId = "G2"),
			),
		)

		val got = service.getWeek(admin(), "C1", start)
		val six = got.days[0].slots.filter { it.hour == 6 }
		assertEquals(2, six.size)
		assertEquals(BigDecimal("36.2"), six.first { it.temperature != null }.temperature)
		assertEquals(70, six.first { it.temperature != null }.pulse)
		assertEquals(BigDecimal("4"), six.first { it.painScore != null }.painScore)
		assertEquals("refused", got.days[0].slots.first { it.hour == 14 }.status)
		assertEquals(1, got.days[0].postOpDay)
		assertEquals("0", got.days[0].stool)
	}

	@Test
	fun `upsertDay requires date`() {
		val ex = assertThrows(BizException::class.java) {
			writeService.upsertDay(
				admin(),
				UpsertVitalDayRequest(cureNo = "C1", values = listOf(VitalDayValueDto("stool", "1"))),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `upsertDay rejects when no day values entered`() {
		val day = LocalDate.now(zone)
		val ex = assertThrows(BizException::class.java) {
			writeService.upsertDay(
				admin(),
				UpsertVitalDayRequest(
					cureNo = "C1",
					recordDate = day,
					values = listOf(
						VitalDayValueDto("stool", null),
						VitalDayValueDto("urine", "  "),
					),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("至少录入一项日项目"))
		verify(vitals, never()).deleteItemsByGroupId(any(), any())
		verify(vitals, never()).insertItem(
			any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `upsertDay succeeds within window`() {
		val day = LocalDate.now(zone)
		val time = day.atStartOfDay(zone).toInstant()
		whenever(vitalRecords.findGroupId("C1", "DAY", time)).thenReturn("GD")
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("D1")
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(
				item("D1", time, "stool", "2/E", groupId = "GD"),
				item("D2", time, "urine", "1800", groupId = "GD"),
				item("D3", time, "weight", null, "卧床", groupId = "GD"),
			),
		)
		val vo = writeService.upsertDay(
			admin(),
			UpsertVitalDayRequest(
				cureNo = "C1",
				recordDate = day,
				values = listOf(
					VitalDayValueDto("stool", "2/E"),
					VitalDayValueDto("urine", "1800"),
					VitalDayValueDto("weight", null, "卧床"),
				),
			),
		)
		assertEquals(day.toString(), vo.recordDate)
		assertEquals("2/E", vo.values.first { it.code == "stool" }.value)
		assertEquals("1800", vo.values.first { it.code == "urine" }.value)
		assertEquals("卧床", vo.values.first { it.code == "weight" }.value1)
		assertTrue(!vo.groupId.isNullOrBlank())
		verify(vitals).deleteItemsByGroupId(
			eq("GD"),
			org.mockito.kotlin.argThat { codes ->
				codes.map { it.lowercase() }.containsAll(listOf("stool", "urine", "weight", "drainage")) &&
					!codes.map { it.lowercase() }.contains("post_op")
			},
		)
	}

	@Test
	fun `upsertDay only deletes and writes enabled day items`() {
		val day = LocalDate.now(zone)
		val time = day.atStartOfDay(zone).toInstant()
		val stoolOnly = VitalDayItemService.DEFAULTS.filter { it.code == "stool" }
		whenever(dayItemCatalog.enabledCodes()).thenReturn(setOf("stool"))
		whenever(dayItemCatalog.enabledByCode()).thenReturn(stoolOnly.associateBy { it.code })
		whenever(vitalRecords.findGroupId("C1", "DAY", time)).thenReturn("GD")
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("D1")
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(item("D1", time, "stool", "1", groupId = "GD")),
		)
		writeService.upsertDay(
			admin(),
			UpsertVitalDayRequest(
				cureNo = "C1",
				recordDate = day,
				values = listOf(
					VitalDayValueDto("stool", "1"),
					VitalDayValueDto("urine", "900"),
					VitalDayValueDto("weight", "60"),
				),
			),
		)
		verify(vitals).deleteItemsByGroupId(
			eq("GD"),
			org.mockito.kotlin.argThat { codes ->
				codes.map { it.lowercase() }.toSet() == setOf("stool")
			},
		)
		verify(vitals).insertItem(
			any(), eq("stool"),
			eq("1"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(vitals, never()).insertItem(
			any(), eq("urine"),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(vitals, never()).insertItem(
			any(), eq("weight"),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `upsertDay rejects outside edit window`() {
		val day = LocalDate.now(zone).minusDays(3)
		val ex = assertThrows(BizException::class.java) {
			writeService.upsertDay(
				admin(),
				UpsertVitalDayRequest(
					cureNo = "C1",
					recordDate = day,
					values = listOf(VitalDayValueDto("stool", "1")),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("超出修改时限"))
		verify(vitals, never()).deleteItemsByGroupId(any(), any())
		verify(vitals, never()).insertItem(
			any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `getWeek puts latest bp in each half-day bucket`() {
		val start = LocalDate.of(2026, 9, 28)
		val day = LocalDate.of(2026, 9, 30)
		val slots = listOf(2, 6, 10, 14, 18, 22).map { h ->
			com.ljq.nursing.modules.vital.api.dto.TempSheetSlotVo(hour = h)
		}
		whenever(vitals.loadTempSheetWeek("C1", start)).thenReturn(
			com.ljq.nursing.modules.vital.api.dto.TempSheetWeekVo(
				header = com.ljq.nursing.modules.vital.api.dto.TempSheetHeaderVo(),
				days = listOf(
					com.ljq.nursing.modules.vital.api.dto.TempSheetDayVo(
						date = day.toString(),
						hospitalDay = 7,
						slots = slots,
					),
				),
				events = emptyList(),
				weekStart = start.toString(),
			),
		)
		val t6 = day.atTime(6, 0).atZone(zone).toInstant()
		val t14 = day.atTime(14, 0).atZone(zone).toInstant()
		val t18 = day.atTime(18, 0).atZone(zone).toInstant()
		whenever(vitals.listItemsInRange(eq("C1"), any(), any())).thenReturn(
			listOf(
				item("B6", t6, "bp", "111", "70", groupId = "G6"),
				item("B14", t14, "bp", "120", "76", groupId = "G14"),
				item("B18", t18, "bp", "90", "110", groupId = "G18"),
			),
		)

		val got = service.getWeek(admin(), "C1", start)
		// 底栏固定 2 条：[00,12) 取 06:00；[12,24) 取 18:00（晚于 14:00）
		val bp = got.days[0].bpReadings
		assertEquals(2, bp.size)
		assertEquals(111, bp[0].sbp)
		assertEquals(70, bp[0].dbp)
		assertEquals(90, bp[1].sbp)
		assertEquals(110, bp[1].dbp)
	}

	@Test
	fun `listGroups SLOT without hour returns day records with snapshot for backfill`() {
		val date = LocalDate.of(2026, 9, 30)
		val t6 = date.atTime(6, 5).atZone(zone).toInstant()
		val t14 = date.atTime(14, 10).atZone(zone).toInstant()
		whenever(vitals.listItemsInRange(eq("C1"), any(), any())).thenReturn(
			listOf(
				item("T1", t6, "temp", "36.5", "36.2", "axillary", groupId = "G6"),
				item("P1", t6, "pulse", "78", groupId = "G6"),
				item("T2", t14, "temp", "37.1", groupId = "G14"),
				item("P2", t14, "pulse", "88", groupId = "G14"),
			),
		)
		val groups = service.listGroups(
			admin(),
			"C1",
			com.ljq.nursing.modules.vital.api.dto.VitalGroupKind.SLOT,
			date,
			hour = null,
		)
		assertEquals(2, groups.size)
		assertEquals("G14", groups[0].groupId)
		assertEquals(14, groups[0].hour)
		assertEquals(BigDecimal("37.1"), groups[0].temperature)
		assertEquals(88, groups[0].pulse)
		assertEquals(true, groups[0].latest)
		assertEquals("G6", groups[1].groupId)
		assertEquals(6, groups[1].hour)
		assertEquals(BigDecimal("36.5"), groups[1].temperature)
		assertEquals(BigDecimal("36.2"), groups[1].temperature2)
		assertEquals("axillary", groups[1].tempRoute)
		assertEquals(78, groups[1].pulse)
	}

	@Test
	fun `listGroups SLOT with hour stays single bucket`() {
		val date = LocalDate.of(2026, 9, 30)
		val t6 = date.atTime(6, 5).atZone(zone).toInstant()
		val t14 = date.atTime(14, 10).atZone(zone).toInstant()
		whenever(vitals.listItemsInRange(eq("C1"), any(), any())).thenReturn(
			listOf(
				item("T1", t6, "temp", "36.5", groupId = "G6"),
				item("T2", t14, "temp", "37.1", groupId = "G14"),
			),
		)
		val groups = service.listGroups(
			admin(),
			"C1",
			com.ljq.nursing.modules.vital.api.dto.VitalGroupKind.SLOT,
			date,
			hour = 6,
		)
		assertEquals(1, groups.size)
		assertEquals("G6", groups[0].groupId)
		assertEquals(6, groups[0].hour)
	}


	@Test
	fun `createVital persists remark as dedicated item`() {
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("I1")
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(
				item("I1", time, "temp", "36.5", groupId = "G1"),
				item("R1", time, "remark", groupId = "G1").copy(remark = "出汗较多"),
			),
		)
		val vo = writeService.createVital(
			admin(),
			CreateVitalRequest(cureNo = "C1", recordTime = time, temperature = BigDecimal("36.5"), remark = "出汗较多"),
		)
		assertEquals("出汗较多", vo.remark)
		verify(vitals).insertItem(
			any(), eq("remark"),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), eq("出汗较多"), any(),
		)
	}

	@Test
	fun `createVital remark-only keeps existing vitals`() {
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		whenever(vitalRecords.findGroupId("C1", "SLOT", time)).thenReturn("G1")
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("R1")
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(
				item("I1", time, "temp", "36.5", groupId = "G1"),
				item("R1", time, "remark", groupId = "G1").copy(remark = "仅备注"),
			),
		)
		val vo = writeService.createVital(
			admin(),
			CreateVitalRequest(cureNo = "C1", recordTime = time, remark = "仅备注"),
		)
		assertEquals("仅备注", vo.remark)
		assertEquals(BigDecimal("36.5"), vo.temperature)
		verify(vitals).deleteItemsByGroupId(eq("G1"), eq(listOf("remark")))
		// 不得整组清空：全组删除只可能以空码列表发生
		verify(vitals, never()).deleteItemsByGroupId(any(), eq(emptyList<String>()))
	}

	@Test
	fun `createVital resave keeps disabled chart and extra history`() {
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		// pain 图内项停用；spo2 扩充项未启用：再保存不得删它们的历史值
		val chartNoPain = VitalSignItemService.DEFAULTS.filter { it.code != "pain" }.associateBy { it.code }
		whenever(signItemCatalog.enabledChartByCode()).thenReturn(chartNoPain)
		whenever(vitalRecords.findGroupId("C1", "SLOT", time)).thenReturn("G1")
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("I1")
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(
				item("I1", time, "temp", "36.5", groupId = "G1"),
				item("H1", time, "pain", "4", groupId = "G1"),
				item("H2", time, "spo2", "98", groupId = "G1"),
			),
		)
		val vo = writeService.createVital(
			admin(),
			CreateVitalRequest(cureNo = "C1", recordTime = time, temperature = BigDecimal("36.5")),
		)
		// 停用项历史值保留并原样带回
		assertEquals(BigDecimal("4"), vo.painScore)
		verify(vitals).deleteItemsByGroupId(
			eq("G1"),
			org.mockito.kotlin.argThat { codes ->
				val set = codes.map { it.lowercase() }.toSet()
				set.containsAll(chartNoPain.keys) &&
					"status" in set && "remark" in set &&
					"pain" !in set && "spo2" !in set
			},
		)
		// 不得整组清空：全组删除只可能以空码列表发生
		verify(vitals, never()).deleteItemsByGroupId(any(), eq(emptyList<String>()))
	}

	@Test
	fun `createVital resave covers enabled extra codes`() {
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		whenever(signItemCatalog.enabledExtraByCode()).thenReturn(
			mapOf("spo2" to VitalSignItemVo("spo2", "血氧", VitalSignItemService.KIND_EXTRA, "%", null, null, 70, 1)),
		)
		whenever(vitalRecords.findGroupId("C1", "SLOT", time)).thenReturn("G1")
		whenever(
			vitals.insertItem(
				any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn("I1")
		whenever(vitals.listItemsByGroupId(eq("C1"), any())).thenReturn(
			listOf(item("I1", time, "temp", "36.5", groupId = "G1")),
		)
		writeService.createVital(
			admin(),
			CreateVitalRequest(
				cureNo = "C1",
				recordTime = time,
				temperature = BigDecimal("36.5"),
				extras = listOf(VitalDayValueDto("spo2", "98")),
			),
		)
		verify(vitals).deleteItemsByGroupId(
			eq("G1"),
			org.mockito.kotlin.argThat { codes -> "spo2" in codes.map { it.lowercase() } },
		)
		verify(vitals).insertItem(
			any(), eq("spo2"),
			eq("98"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `createVital rejects blank remark without data`() {
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		val ex = assertThrows(BizException::class.java) {
			writeService.createVital(admin(), CreateVitalRequest(cureNo = "C1", recordTime = time, remark = "   "))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createVital converts duplicate key to conflict`() {
		val time = Instant.now().truncatedTo(ChronoUnit.MINUTES)
		whenever(vitalRecords.findGroupId("C1", "SLOT", time)).thenReturn(null)
		whenever(
			vitalRecords.upsert(
				any(), any(), any(), any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any(), any(),
			),
		).thenThrow(org.springframework.dao.DuplicateKeyException("Duplicate entry for uk_lmn_vital_record_key"))
		val ex = assertThrows(BizException::class.java) {
			writeService.createVital(admin(), CreateVitalRequest(cureNo = "C1", recordTime = time, temperature = BigDecimal("36.5")))
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `upsertDay converts duplicate key to conflict`() {
		val day = LocalDate.now(zone)
		val time = day.atStartOfDay(zone).toInstant()
		whenever(vitalRecords.findGroupId("C1", "DAY", time)).thenReturn(null)
		whenever(
			vitalRecords.upsert(
				any(), any(), any(), any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any(), any(),
			),
		).thenThrow(org.springframework.dao.DuplicateKeyException("Duplicate entry for uk_lmn_vital_record_key"))
		val ex = assertThrows(BizException::class.java) {
			writeService.upsertDay(admin(), UpsertVitalDayRequest(cureNo = "C1", recordDate = day, values = listOf(VitalDayValueDto("stool", "1"))))
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `createVital rejects future record time`() {
		val time = Instant.now().plus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES)
		val ex = assertThrows(BizException::class.java) {
			writeService.createVital(admin(), CreateVitalRequest(cureNo = "C1", recordTime = time, temperature = BigDecimal("36.5")))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(vitals, never()).insertItem(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `upsertDay rejects future date`() {
		val day = LocalDate.now(zone).plusDays(2)
		val ex = assertThrows(BizException::class.java) {
			writeService.upsertDay(admin(), UpsertVitalDayRequest(cureNo = "C1", recordDate = day, values = listOf(VitalDayValueDto("stool", "1"))))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `listGroups rejects out of range hour`() {
		val ex = assertThrows(BizException::class.java) {
			service.listGroups(admin(), "C1", com.ljq.nursing.modules.vital.api.dto.VitalGroupKind.SLOT, LocalDate.of(2026, 9, 30), hour = 25)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `listGroups rejects out of range minute`() {
		val ex = assertThrows(BizException::class.java) {
			service.listGroups(admin(), "C1", com.ljq.nursing.modules.vital.api.dto.VitalGroupKind.SLOT, LocalDate.of(2026, 9, 30), hour = 6, minute = 99)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `write transactions stay on Spring bean entry points`() {
		val create = VitalWriteService::class.java.getDeclaredMethod(
			"createVital", LoginUser::class.java, CreateVitalRequest::class.java,
		)
		val upsertDay = VitalWriteService::class.java.getDeclaredMethod(
			"upsertDay", LoginUser::class.java, UpsertVitalDayRequest::class.java,
		)
		assertTrue(create.isAnnotationPresent(Transactional::class.java))
		assertTrue(upsertDay.isAnnotationPresent(Transactional::class.java))
	}

	@Test
	fun `snapshot codec keeps root and item order stable`() {
		val time = Instant.parse("2026-11-24T08:00:00Z")
		val visit = AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "C1", "W1")
		val rows = listOf(
			item("I2", time, "temp", "37.0"),
			item("I3", time, "pulse", "78"),
			item("I1", time, "temp", "36.5"),
		)
		val json = VitalSnapshotCodec.buildItemsJson(visit, "SLOT", time, null, "G1", rows)
		val reordered = VitalSnapshotCodec.buildItemsJson(visit, "SLOT", time, null, "G1", rows.reversed())
		assertEquals(json, reordered)

		val root = ObjectMapper().readTree(json)
		assertEquals(
			listOf("groupId", "kind", "visitId", "cureNo", "patientId", "wardCode", "recordTime", "recordDate", "items"),
			root.fieldNames().asSequence().toList(),
		)
		assertEquals(listOf("pulse", "temp", "temp"), root["items"].map { it["code"].asText() })
		assertEquals(listOf("78", "36.5", "37.0"), root["items"].map { it["value"].asText() })
	}

	private fun item(
		id: String,
		recordTime: Instant,
		code: String,
		value: String? = null,
		value1: String? = null,
		value2: String? = null,
		groupId: String? = null,
	) = VitalJdbcRepository.ItemRow(
		id = id, visitId = 1, cureNo = "C1", patientId = "P1", recordTime = recordTime,
		itemCode = code, value = value, value1 = value1, value2 = value2, value3 = null, value4 = null,
		remark = null, groupId = groupId, createTime = recordTime, createName = "超管",
	)

	private fun admin() = LoginUser(
		id = 1, empNo = "Admin", name = "超管", reserved = true, roles = listOf("ADMIN"),
		permissions = emptyList(), dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)
}
