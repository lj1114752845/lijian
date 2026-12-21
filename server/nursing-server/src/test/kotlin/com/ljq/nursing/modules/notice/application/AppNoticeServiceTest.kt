package com.ljq.nursing.modules.notice.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.notice.domain.AppNoticeBizTypes
import com.ljq.nursing.modules.notice.domain.AppNoticeLevels
import com.ljq.nursing.modules.notice.api.dto.NoticeBroadcastRequest
import com.ljq.nursing.modules.notice.domain.AppNoticeScopes
import com.ljq.nursing.modules.notice.infra.AppNoticeJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.PermissionCodes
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
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AppNoticeServiceTest {

	@Mock
	lateinit var repo: AppNoticeJdbcRepository

	@Mock
	lateinit var realtime: RealtimePublisher

	lateinit var service: AppNoticeService

	@BeforeEach
	fun setUp() {
		service = AppNoticeService(repo, realtime)
		// 默认数据范围下可选病区只有 W1（与 nurse() 的 dataScope 一致）
		whenever(repo.listWardOptionsFor(any(), any(), any())).thenReturn(listOf("W1" to "病区一"))
	}

	@Test
	fun `listMine returns unreadCount and items`() {
		whenever(repo.listVisibleForEmp("N01", null, 51, null)).thenReturn(
			listOf(
				row(id = 2, readAt = null),
				row(id = 1, readAt = Instant.parse("2026-10-21T00:00:00Z")),
			),
		)
		whenever(repo.countUnread("N01")).thenReturn(1)

		val vo = service.listMine(nurse("N01"))

		assertEquals(1, vo.unreadCount)
		assertEquals(2, vo.items.size)
		assertEquals(false, vo.items[0].read)
		assertEquals(true, vo.items[1].read)
	}

	@Test
	fun `listMine first page reports hasMore when older notices exist`() {
		whenever(repo.listVisibleForEmp("N01", null, 51, null)).thenReturn(
			(1L..51L).map { row(id = it, readAt = null) },
		)
		whenever(repo.countUnread("N01")).thenReturn(0)

		val vo = service.listMine(nurse("N01"))

		assertEquals(50, vo.items.size)
		assertEquals(true, vo.hasMore)
	}

	@Test
	fun `listMine next page uses beforeId cursor and stops at end`() {
		whenever(repo.listVisibleForEmp("N01", null, 51, 7L)).thenReturn(
			(1L..7L).map { row(id = it, readAt = null) },
		)
		whenever(repo.countUnread("N01")).thenReturn(0)

		val vo = service.listMine(nurse("N01"), null, 50, 7L)

		assertEquals(7, vo.items.size)
		assertEquals(false, vo.hasMore)
		verify(repo).listVisibleForEmp("N01", null, 51, 7L)
	}

	@Test
	fun `listMine ignores non-positive cursor and clamps page size`() {
		whenever(repo.countUnread("N01")).thenReturn(0)

		service.listMine(nurse("N01"), null, 500, 0L)

		// 非正游标当首页；页大小钳到 50，多取 1 条 = 51
		verify(repo).listVisibleForEmp("N01", null, 51, null)
	}

	@Test
	fun `markRead rejects invisible notice`() {
		whenever(repo.findById(9L)).thenReturn(row(id = 9, readAt = null))
		whenever(repo.isVisibleTo(9L, "N01", null, false)).thenReturn(false)
		val ex = assertThrows(BizException::class.java) {
			service.markRead(nurse("N01"), 9L)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).markRead(any(), any(), any())
	}

	@Test
	fun `markRead marks for visible user`() {
		whenever(repo.findById(9L)).thenReturn(row(id = 9, readAt = null))
		whenever(repo.isVisibleTo(9L, "N01", null, false)).thenReturn(true)
		service.markRead(nurse("N01"), 9L)
		verify(repo).markRead(eq(9L), eq("N01"), any())
	}

	@Test
	fun `markRead uses screen visibility for sender on dashboard`() {
		whenever(repo.findById(9L)).thenReturn(row(id = 9, readAt = null).copy(screenEnabled = true))
		whenever(repo.isVisibleTo(9L, "N1", null, true)).thenReturn(true)

		service.markRead(nurse("N1"), 9L, screenOnly = true)

		verify(repo).isVisibleTo(9L, "N1", null, true)
		verify(repo).markRead(eq(9L), eq("N1"), any())
	}

	@Test
	fun `markRead rejects ward outside data scope`() {
		val ex = assertThrows(BizException::class.java) {
			service.markRead(nurse("N01"), 9L, "W9")
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).markRead(any(), any(), any())
	}

	@Test
	fun `markRead accepts ward inside data scope`() {
		whenever(repo.findById(9L)).thenReturn(row(id = 9, readAt = null))
		whenever(repo.isVisibleTo(9L, "N01", "W1", false)).thenReturn(true)
		service.markRead(nurse("N01"), 9L, "W1")
		verify(repo).markRead(eq(9L), eq("N01"), any())
	}

	@Test
	fun `list operations accept child ward granted through dept scope`() {
		whenever(repo.listWardOptionsFor(false, emptyList(), listOf("D1"))).thenReturn(listOf("W1" to "病区一"))
		whenever(repo.listVisibleForEmp("N01", "W1", 51, null, false)).thenReturn(emptyList())
		whenever(repo.countUnread("N01", "W1", false)).thenReturn(0)
		whenever(repo.listPendingAck("N01", "W1", 20, false)).thenReturn(emptyList())

		service.listMine(deptScopedNurse(), "W1")
		service.listPendingAck(deptScopedNurse(), "W1")

		verify(repo, times(2)).listWardOptionsFor(false, emptyList(), listOf("D1"))
		verify(repo).listVisibleForEmp("N01", "W1", 51, null, false)
		verify(repo).listPendingAck("N01", "W1", 20, false)
	}

	@Test
	fun `markRead accepts child ward granted through dept scope`() {
		whenever(repo.listWardOptionsFor(false, emptyList(), listOf("D1"))).thenReturn(listOf("W1" to "病区一"))
		whenever(repo.findById(9L)).thenReturn(row(id = 9, readAt = null))
		whenever(repo.isVisibleTo(9L, "N01", "W1", false)).thenReturn(true)

		service.markRead(deptScopedNurse(), 9L, "W1")

		verify(repo).isVisibleTo(9L, "N01", "W1", false)
		verify(repo).markRead(eq(9L), eq("N01"), any())
	}

	@Test
	fun `markAllRead accepts child ward granted through dept scope`() {
		whenever(repo.listWardOptionsFor(false, emptyList(), listOf("D1"))).thenReturn(listOf("W1" to "病区一"))

		service.markAllRead(deptScopedNurse(), "W1")

		verify(repo).listWardOptionsFor(false, emptyList(), listOf("D1"))
		verify(repo).markAllRead(eq("N01"), any(), eq("W1"))
	}

	@Test
	fun `markAllRead rejects ward outside dept scope children`() {
		val ex = assertThrows(BizException::class.java) {
			service.markAllRead(deptScopedNurse(), "W9")
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).markAllRead(any(), any(), anyOrNull())
	}

	@Test
	fun `ack accepts child ward granted through dept scope`() {
		whenever(repo.listWardOptionsFor(false, emptyList(), listOf("D1"))).thenReturn(listOf("W1" to "病区一"))
		whenever(repo.findById(5L)).thenReturn(row(id = 5L, readAt = null).copy(level = AppNoticeLevels.IMPORTANT))
		whenever(repo.isVisibleTo(5L, "N01", "W1", false)).thenReturn(true)
		whenever(repo.findAckAt(5L, "N01")).thenReturn(null)

		service.ack(deptScopedNurse(), 5L, "W1")

		verify(repo).isVisibleTo(5L, "N01", "W1", false)
		verify(repo).ack(eq(5L), eq("N01"), any())
	}

	@Test
	fun `notifyQcCheckStart skips blank assignee`() {
		service.notifyQcCheckStart(
			planId = 5L,
			planNo = "CP1",
			planTitle = "自查",
			wardCode = "W1",
			assigneeEmpNo = "  ",
			actor = AuditActor("Admin", "超管"),
		)
		verify(repo, never()).insertNotice(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `notifyQcCheckStart publishes list notice with recipient`() {
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(100L)

		service.notifyQcCheckStart(
			planId = 5L,
			planNo = "CP202610150001",
			planTitle = "本周自查",
			wardCode = "W1",
			assigneeEmpNo = "N01",
			actor = AuditActor("Admin", "超管"),
		)

		verify(repo).insertNotice(
			eq("质控检查已开始"),
			org.mockito.kotlin.check { c ->
				assertTrue(c!!.contains("本周自查"))
				assertTrue(c.contains("CP202610150001"))
			},
			eq(AppNoticeBizTypes.QC_CHECK_START),
			eq("5"),
			eq("W1"),
			eq("CP202610150001"),
			eq(AppNoticeScopes.LIST),
			any(),
			anyOrNull(),
			eq(false),
		)
		verify(repo).addRecipients(eq(100L), eq(listOf("N01")))
		verify(realtime).noticeChanged(
			eq(100L),
			eq("CREATE"),
			eq("质控检查已开始"),
			eq(AppNoticeScopes.LIST),
			eq(listOf("N01")),
			eq(AppNoticeBizTypes.QC_CHECK_START),
			anyOrNull(),
			anyOrNull(),
			eq(false),
			anyOrNull(),
		)
	}

	@Test
	fun `publishToAll inserts ALL scope`() {
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(7L)

		val id = service.publishToAll(
			title = "系统维护",
			content = "今晚停机",
			actor = AuditActor("Admin", "超管"),
		)

		assertEquals(7L, id)
		verify(repo).insertNotice(
			eq("系统维护"),
			eq("今晚停机"),
			eq(null),
			eq(null),
			eq(null),
			eq(null),
			eq(AppNoticeScopes.ALL),
			any(),
			anyOrNull(),
			eq(false),
		)
		verify(repo, never()).addRecipients(any(), any())
		verify(realtime).noticeChanged(
			eq(7L),
			eq("CREATE"),
			eq("系统维护"),
			eq(AppNoticeScopes.ALL),
			eq(null),
			eq(null),
			anyOrNull(),
			anyOrNull(),
			eq(false),
			anyOrNull(),
		)
	}

	@Test
	fun `stats returns acked and pending users for important ward notice`() {
		val stamp = Instant.parse("2026-11-24T01:12:03Z")
		val notice = row(id = 5L, readAt = null).copy(
			scope = AppNoticeScopes.WARD,
			level = AppNoticeLevels.IMPORTANT,
			createBy = "N1",
		)
		whenever(repo.findById(5L)).thenReturn(notice)
		whenever(repo.listWardNurses("W1")).thenReturn(
			listOf("N01" to "张三", "N02" to "李四", "N03" to "王五"),
		)
		whenever(repo.listReceipts(5L)).thenReturn(
			listOf(
				AppNoticeJdbcRepository.ReceiptRow("N01", "张三", stamp, stamp),
				AppNoticeJdbcRepository.ReceiptRow("N02", null, stamp, null),
			),
		)
		whenever(repo.countRead(5L)).thenReturn(2)
		whenever(repo.countAcked(5L)).thenReturn(1)

		val vo = service.stats(nurse("N1"), 5L)

		assertEquals(1, vo.ackedUsers.size)
		assertEquals("张三", vo.ackedUsers[0].name)
		assertEquals("N01", vo.ackedUsers[0].empNo)
		assertEquals("2026-11-24 09:12:03", vo.ackedUsers[0].at)
		assertEquals(listOf("N02", "N03"), vo.pendingUsers.map { it.empNo })
		assertEquals(2, vo.pendingCount)
		assertEquals("李四", vo.pendingUsers[0].name)
		assertEquals(null, vo.pendingUsers[0].at)
		assertEquals(false, vo.receiptTruncated)
	}

	@Test
	fun `recipient candidates exclude sender`() {
		whenever(repo.listWardNurses("W1", "N1")).thenReturn(listOf("N02" to "李四"))

		val vo = service.listRecipientCandidates(nurse("N1"), "W1")

		assertEquals(listOf("N02"), vo.map { it.empNo })
	}

	@Test
	fun `preview ward recipients excludes sender`() {
		whenever(repo.countWardNurses("W1", "N1")).thenReturn(9)
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND_WARD))

		val vo = service.previewRecipients(
			user,
			NoticeBroadcastRequest(title = "停水通知", scope = AppNoticeScopes.WARD, wardCode = "W1"),
		)

		assertEquals(9, vo.recipients)
	}

	@Test
	fun `broadcast list drops self from recipients`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))
		whenever(repo.countNursesInWard("W1", listOf("N02"))).thenReturn(1)
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(11L)

		val vo = service.broadcast(
			user,
			NoticeBroadcastRequest(
				title = "开会",
				scope = AppNoticeScopes.LIST,
				wardCode = "W1",
				empNos = listOf("N1", "N02", "n1"),
			),
		)

		verify(repo).addRecipients(11L, listOf("N02"))
		assertEquals(1, vo.recipients)
	}

	// ---- 发送范围：下拉与校验同源（按数据范围解析可选病区） ----

	@Test
	fun `sendScope lists wards resolved from data scope and gates all flag by permission`() {
		whenever(repo.listWardOptionsFor(false, listOf("W1"), emptyList())).thenReturn(
			listOf("W1" to "病区一", "W2" to "病区二"),
		)

		val scoped = service.sendScope(nurse("N1"))

		assertEquals(listOf("W1", "W2"), scoped.wards.map { it.code })
		assertEquals("病区一", scoped.wards[0].name)
		assertEquals(false, scoped.all)

		// 全院数据范围（wards 常为空）也要能列出病区：按 all 解析，不按 wards
		val allScope = DataScope(all = true, wards = emptyList(), depts = emptyList())
		whenever(repo.listWardOptionsFor(true, emptyList(), emptyList())).thenReturn(listOf("W1" to "病区一"))
		assertEquals(1, service.sendScope(nurse("N1").copy(dataScope = allScope)).wards.size)

		// 全院开关 = 全院数据范围 + notice:send-all，缺一不可
		assertEquals(false, service.sendScope(nurse("N1").copy(dataScope = allScope)).all)
		assertEquals(
			true,
			service.sendScope(
				nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND_ALL), dataScope = allScope),
			).all,
		)
	}

	@Test
	fun `broadcast accepts ward granted through dept scope`() {
		// dataScope.wards 为空、仅科室授权：可选病区由仓储按 depts 解析，不得误拦
		whenever(repo.listWardOptionsFor(false, emptyList(), listOf("D1"))).thenReturn(listOf("W1" to "病区一"))
		val user = nurse("N1").copy(
			permissions = listOf(PermissionCodes.NOTICE_SEND),
			dataScope = DataScope(all = false, wards = emptyList(), depts = listOf("D1")),
		)
		whenever(repo.countWardNurses("W1", "N1")).thenReturn(2)
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(3L)

		val vo = service.broadcast(
			user,
			NoticeBroadcastRequest(title = "开会", scope = AppNoticeScopes.WARD, wardCode = "W1"),
		)

		assertEquals(2, vo.recipients)
	}

	// ---- 发送：服务端范围校验 / 缺参（不依赖前端藏按钮） ----

	@Test
	fun `broadcast rejects ward outside data scope`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))

		val ex = assertThrows(BizException::class.java) {
			service.broadcast(user, NoticeBroadcastRequest(title = "开会", scope = AppNoticeScopes.WARD, wardCode = "W9"))
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).insertNotice(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `broadcast ALL requires send-all permission and all data scope`() {
		val req = NoticeBroadcastRequest(title = "全院停水", scope = AppNoticeScopes.ALL)

		val noPerm = assertThrows(BizException::class.java) {
			service.broadcast(nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND)), req)
		}
		assertEquals(ApiCodes.FORBIDDEN, noPerm.code)

		val noScope = assertThrows(BizException::class.java) {
			service.broadcast(nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND_ALL)), req)
		}
		assertEquals(ApiCodes.FORBIDDEN, noScope.code)
		verify(repo, never()).insertNotice(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `broadcast rejects blank title missing ward and invalid level`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))

		val blank = assertThrows(BizException::class.java) {
			service.broadcast(user, NoticeBroadcastRequest(title = "  ", scope = AppNoticeScopes.WARD, wardCode = "W1"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, blank.code)

		val noWard = assertThrows(BizException::class.java) {
			service.broadcast(user, NoticeBroadcastRequest(title = "开会", scope = AppNoticeScopes.WARD, wardCode = " "))
		}
		assertEquals(ApiCodes.BAD_REQUEST, noWard.code)

		val badLevel = assertThrows(BizException::class.java) {
			service.broadcast(
				user,
				NoticeBroadcastRequest(title = "开会", level = "URGENT", scope = AppNoticeScopes.WARD, wardCode = "W1"),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, badLevel.code)
		verify(repo, never()).insertNotice(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `broadcast LIST rejects outsider and self-only recipients`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))
		whenever(repo.countNursesInWard("W1", listOf("N99"))).thenReturn(0)

		val outsider = assertThrows(BizException::class.java) {
			service.broadcast(
				user,
				NoticeBroadcastRequest(title = "开会", scope = AppNoticeScopes.LIST, wardCode = "W1", empNos = listOf("N99")),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, outsider.code)

		val selfOnly = assertThrows(BizException::class.java) {
			service.broadcast(
				user,
				NoticeBroadcastRequest(title = "开会", scope = AppNoticeScopes.LIST, wardCode = "W1", empNos = listOf("N1")),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, selfOnly.code)
		verify(repo, never()).insertNotice(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `broadcast WARD counts recipients and pushes CREATE with level`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))
		whenever(repo.countWardNurses("W1", "N1")).thenReturn(3)
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(21L)

		val vo = service.broadcast(
			user,
			NoticeBroadcastRequest(
				title = "停电演练",
				level = AppNoticeLevels.IMPORTANT,
				scope = AppNoticeScopes.WARD,
				wardCode = "W1",
			),
		)

		assertEquals(21L, vo.id)
		assertEquals(3, vo.recipients)
		verify(repo, never()).addRecipients(any(), any())
		verify(realtime).noticeChanged(
			eq(21L),
			eq("CREATE"),
			eq("停电演练"),
			eq(AppNoticeScopes.WARD),
			eq(null),
			eq(null),
			eq(AppNoticeLevels.IMPORTANT),
			eq("W1"),
			eq(false),
			anyOrNull(),
		)
	}

	@Test
	fun `broadcast no longer rate limits repeated sends`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))
		whenever(repo.countWardNurses("W1", "N1")).thenReturn(1)
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(1L)

		// 同人连续第 4 条仍成功（内网量级低，已取消限流）
		repeat(4) { i ->
			service.broadcast(user, NoticeBroadcastRequest(title = "通知$i", scope = AppNoticeScopes.WARD, wardCode = "W1"))
		}

		verify(repo, times(4)).insertNotice(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any(),
		)
	}

	// ---- 重要消息确认 / 撤回 ----

	@Test
	fun `ack rejects non-important notice`() {
		whenever(repo.findById(5L)).thenReturn(row(id = 5L, readAt = null))

		val ex = assertThrows(BizException::class.java) {
			service.ack(nurse("N01"), 5L)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).ack(any(), any(), any())
	}

	@Test
	fun `ack uses screen visibility for sender on dashboard`() {
		val notice = row(id = 5L, readAt = null).copy(
			level = AppNoticeLevels.IMPORTANT,
			screenEnabled = true,
		)
		whenever(repo.findById(5L)).thenReturn(notice)
		whenever(repo.isVisibleTo(5L, "N1", null, true)).thenReturn(true)
		whenever(repo.findAckAt(5L, "N1")).thenReturn(null)

		service.ack(nurse("N1"), 5L, screenOnly = true)

		verify(repo).isVisibleTo(5L, "N1", null, true)
		verify(repo).ack(eq(5L), eq("N1"), any())
	}

	@Test
	fun `ack rejects invisible notice`() {
		whenever(repo.findById(5L)).thenReturn(row(id = 5L, readAt = null).copy(level = AppNoticeLevels.IMPORTANT))
		whenever(repo.isVisibleTo(5L, "N01", null, false)).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.ack(nurse("N01"), 5L)
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).ack(any(), any(), any())
	}

	@Test
	fun `ack rejects ward outside data scope`() {
		val ex = assertThrows(BizException::class.java) {
			service.ack(nurse("N01"), 5L, "W9")
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).ack(any(), any(), any())
	}

	@Test
	fun `ack accepts ward inside data scope`() {
		whenever(repo.findById(5L)).thenReturn(row(id = 5L, readAt = null).copy(level = AppNoticeLevels.IMPORTANT))
		whenever(repo.isVisibleTo(5L, "N01", "W1", false)).thenReturn(true)
		whenever(repo.findAckAt(5L, "N01")).thenReturn(null)

		service.ack(nurse("N01"), 5L, "W1")

		verify(repo).ack(eq(5L), eq("N01"), any())
	}

	@Test
	fun `ack is idempotent and returns first ack time`() {
		val first = Instant.parse("2026-11-24T01:00:00Z")
		whenever(repo.findById(5L)).thenReturn(row(id = 5L, readAt = null).copy(level = AppNoticeLevels.IMPORTANT))
		whenever(repo.isVisibleTo(5L, "N01", null, false)).thenReturn(true)
		whenever(repo.findAckAt(5L, "N01")).thenReturn(null, first)

		service.ack(nurse("N01"), 5L)
		val second = service.ack(nurse("N01"), 5L)

		assertEquals("2026-11-24 09:00:00", second)
		verify(repo, times(1)).ack(eq(5L), eq("N01"), any())
	}

	@Test
	fun `withdraw rejects non-owner without admin permission`() {
		whenever(repo.findById(5L)).thenReturn(row(id = 5L, readAt = null).copy(createBy = "N9"))

		val ex = assertThrows(BizException::class.java) {
			service.withdraw(nurse("N1"), 5L)
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).withdraw(any(), any(), any())
	}

	@Test
	fun `withdraw by owner succeeds then conflicts when already withdrawn`() {
		whenever(repo.findById(5L)).thenReturn(row(id = 5L, readAt = null).copy(createBy = "n1"))
		whenever(repo.withdraw(eq(5L), eq("N1"), any())).thenReturn(1, 0)

		service.withdraw(nurse("N1"), 5L)

		val ex = assertThrows(BizException::class.java) {
			service.withdraw(nurse("N1"), 5L)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(realtime).noticeChanged(
			eq(5L), eq("WITHDRAW"), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			eq(false), anyOrNull(),
		)
	}

	@Test
	fun `broadcast persists screen flag and pushes it`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))
		whenever(repo.countWardNurses("W1", "N1")).thenReturn(2)
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(31L)

		service.broadcast(
			user,
			NoticeBroadcastRequest(
				title = "大屏公告",
				level = AppNoticeLevels.IMPORTANT,
				scope = AppNoticeScopes.WARD,
				wardCode = "W1",
				screenEnabled = true,
			),
		)

		verify(repo).insertNotice(
			eq("大屏公告"),
			anyOrNull(),
			eq(null),
			eq(null),
			eq("W1"),
			eq(null),
			eq(AppNoticeScopes.WARD),
			any(),
			eq(AppNoticeLevels.IMPORTANT),
			eq(true),
		)
		verify(realtime).noticeChanged(
			eq(31L),
			eq("CREATE"),
			eq("大屏公告"),
			eq(AppNoticeScopes.WARD),
			eq(null),
			eq(null),
			eq(AppNoticeLevels.IMPORTANT),
			eq("W1"),
			eq(true),
			anyOrNull(),
		)
	}

	@Test
	fun `broadcast normal forces screen flag off`() {
		val user = nurse("N1").copy(permissions = listOf(PermissionCodes.NOTICE_SEND))
		whenever(repo.countWardNurses("W1", "N1")).thenReturn(2)
		whenever(
			repo.insertNotice(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any()),
		).thenReturn(32L)

		service.broadcast(
			user,
			NoticeBroadcastRequest(
				title = "普通公告",
				level = AppNoticeLevels.NORMAL,
				scope = AppNoticeScopes.WARD,
				wardCode = "W1",
				screenEnabled = true,
			),
		)

		verify(repo).insertNotice(
			eq("普通公告"),
			anyOrNull(),
			eq(null),
			eq(null),
			eq("W1"),
			eq(null),
			eq(AppNoticeScopes.WARD),
			any(),
			eq(AppNoticeLevels.NORMAL),
			eq(false),
		)
		verify(realtime).noticeChanged(
			eq(32L),
			eq("CREATE"),
			eq("普通公告"),
			eq(AppNoticeScopes.WARD),
			eq(null),
			eq(null),
			eq(AppNoticeLevels.NORMAL),
			eq("W1"),
			eq(false),
			anyOrNull(),
		)
	}

	@Test
	fun `listMine forwards screenOnly to repository and counters`() {
		whenever(repo.listVisibleForEmp("N1", "W1", 51, null, true)).thenReturn(
			listOf(row(id = 1L, readAt = null).copy(screenEnabled = true)),
		)
		whenever(repo.countUnread("N1", "W1", true)).thenReturn(1)
		whenever(repo.countPendingAck("N1", "W1", true)).thenReturn(73)

		val vo = service.listMine(nurse("N1"), "W1", 50, null, screenOnly = true)

		assertEquals(1, vo.items.size)
		assertEquals(true, vo.items[0].screenEnabled)
		assertEquals(73, vo.pendingAckCount)
		verify(repo).listVisibleForEmp("N1", "W1", 51, null, true)
		verify(repo).countUnread("N1", "W1", true)
		verify(repo).countPendingAck("N1", "W1", true)
		verify(repo, never()).listPendingAck(any(), anyOrNull(), any(), any())
	}

	private fun deptScopedNurse() = nurse("N01").copy(
		dataScope = DataScope(all = false, wards = emptyList(), depts = listOf("D1")),
	)

	private fun nurse(empNo: String) = LoginUser(
		id = 2,
		empNo = empNo,
		name = "护士",
		reserved = false,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = false, wards = listOf("W1"), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "病区",
	)

	private fun row(
		id: Long,
		readAt: Instant?,
	) = AppNoticeJdbcRepository.Row(
		id = id,
		title = "质控检查已开始",
		content = "请配合",
		bizType = AppNoticeBizTypes.QC_CHECK_START,
		bizRefId = "5",
		wardCode = "W1",
		planNo = "CP1",
		scope = AppNoticeScopes.LIST,
		level = "NORMAL",
		readAt = readAt,
		ackAt = null,
		withdrawnAt = null,
		createTime = Instant.parse("2026-10-21T01:00:00Z"),
		createBy = "N1",
		createName = "护士",
	)
}
