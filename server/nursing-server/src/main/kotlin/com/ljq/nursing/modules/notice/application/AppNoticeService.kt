package com.ljq.nursing.modules.notice.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.notice.api.dto.AppNoticeMineVo
import com.ljq.nursing.modules.notice.api.dto.AppNoticeVo
import com.ljq.nursing.modules.notice.api.dto.NoticeBroadcastRequest
import com.ljq.nursing.modules.notice.api.dto.NoticeBroadcastVo
import com.ljq.nursing.modules.notice.api.dto.NoticeRecipientVo
import com.ljq.nursing.modules.notice.api.dto.NoticeReceiptUserVo
import com.ljq.nursing.modules.notice.api.dto.NoticeRecipientsPreviewVo
import com.ljq.nursing.modules.notice.api.dto.NoticeSendScopeVo
import com.ljq.nursing.modules.notice.api.dto.NoticeStatsVo
import com.ljq.nursing.modules.notice.api.dto.NoticeWardVo
import com.ljq.nursing.modules.notice.domain.AppNoticeBizTypes
import com.ljq.nursing.modules.notice.domain.AppNoticeLevels
import com.ljq.nursing.modules.notice.domain.AppNoticeScopes
import com.ljq.nursing.modules.notice.infra.AppNoticeJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Service
class AppNoticeService(
	private val repo: AppNoticeJdbcRepository,
	private val realtime: RealtimePublisher,
) {
	private val dateTimeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
		.withZone(ZoneId.of("Asia/Shanghai"))

	/**
	 * 收件箱（游标分页）：首页不传 [beforeId]；翻页传上一页最后一条 id。
	 * 多取 1 条判断是否还有更早的通知；未读数/待确认数每页都带回最新值。
	 */
	fun listMine(
		user: LoginUser,
		wardCode: String? = null,
		limit: Int = MINE_PAGE_SIZE,
		beforeId: Long? = null,
		/** 大屏模式：只返回勾选「发往大屏」的通知 */
		screenOnly: Boolean = false,
	): AppNoticeMineVo {
		val emp = user.empNo.trim()
		val ward = wardCode?.trim()?.ifBlank { null }?.also { assertWardInScope(user, it) }
		val size = limit.coerceIn(1, MINE_PAGE_SIZE)
		val cursor = beforeId?.takeIf { it > 0 }
		val rows = repo.listVisibleForEmp(emp, ward, size + 1, cursor, screenOnly)
		val hasMore = rows.size > size
		return AppNoticeMineVo(
			unreadCount = repo.countUnread(emp, ward, screenOnly),
			pendingAckCount = repo.countPendingAck(emp, ward, screenOnly),
			items = rows.take(size).map { toVo(it) },
			hasMore = hasMore,
		)
	}

	/** 强制弹窗队列（重要且未确认），登录/重连后拉取，保证「不点确认就一直弹」。 */
	fun listPendingAck(
		user: LoginUser,
		wardCode: String? = null,
		screenOnly: Boolean = false,
	): List<AppNoticeVo> {
		val ward = wardCode?.trim()?.ifBlank { null }?.also { assertWardInScope(user, it) }
		return repo.listPendingAck(user.empNo, ward, screenOnly = screenOnly).map { toVo(it) }
	}

	@Transactional
	fun markRead(user: LoginUser, id: Long, wardCode: String? = null, screenOnly: Boolean = false) {
		val ward = wardCode?.trim()?.ifBlank { null }?.also { assertWardInScope(user, it) }
		repo.findById(id) ?: throw BizException.badRequest("通知不存在")
		if (!repo.isVisibleTo(id, user.empNo, ward, screenOnly)) {
			throw BizException.forbidden("无权操作该通知")
		}
		repo.markRead(id, user.empNo, Instant.now())
	}

	@Transactional
	fun markAllRead(user: LoginUser, wardCode: String? = null) {
		val ward = wardCode?.trim()?.ifBlank { null }?.also { assertWardInScope(user, it) }
		repo.markAllRead(user.empNo, Instant.now(), ward)
	}

	/**
	 * 重要消息确认：幂等；重复调用返回首次确认时间。
	 * 只有 IMPORTANT 走这里，普通消息用 [markRead]。
	 */
	@Transactional
	fun ack(user: LoginUser, id: Long, wardCode: String? = null, screenOnly: Boolean = false): String {
		val ward = wardCode?.trim()?.ifBlank { null }?.also { assertWardInScope(user, it) }
		val row = repo.findById(id) ?: throw BizException.badRequest("通知不存在")
		if (!AppNoticeLevels.isImportant(row.level)) {
			throw BizException.badRequest("该通知不是重要消息，无需确认")
		}
		if (!repo.isVisibleTo(id, user.empNo, ward, screenOnly)) {
			throw BizException.forbidden("无权操作该通知")
		}
		val existing = repo.findAckAt(id, user.empNo)
		if (existing != null) return dateTimeFmt.format(existing)
		val at = Instant.now()
		repo.ack(id, user.empNo, at)
		pushNoticeSse(
			id,
			row.title,
			row.scope,
			listOf(user.empNo),
			row.bizType,
			row.level,
			"ACK",
			row.wardCode,
			row.screenEnabled,
		)
		return dateTimeFmt.format(at)
	}

	/** 「指定人员」候选：本病区在职护士（工号+姓名），供下拉多选。 */
	fun listRecipientCandidates(user: LoginUser, wardCode: String?): List<NoticeRecipientVo> {
		val ward = wardCode?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("必须指定 wardCode")
		assertWardInScope(user, ward)
		return repo.listWardNurses(ward, user.empNo).map { (empNo, name) ->
			NoticeRecipientVo(empNo = empNo, name = name)
		}
	}

	/** 我可发送的范围（前端下拉）：全院开关 + 可选病区列表。 */
	fun sendScope(user: LoginUser): NoticeSendScopeVo {
		val all = user.dataScope.all && user.hasPermission(PermissionCodes.NOTICE_SEND_ALL)
		// 病区下拉与发送范围校验同源：按数据范围解析（全院范围的 wards 常为空，不能只按它查）
		val scope = user.dataScope
		val wards = repo.listWardOptionsFor(scope.all, scope.wards, scope.depts).map { (code, name) ->
			NoticeWardVo(code = code, name = name)
		}
		return NoticeSendScopeVo(all = all, wards = wards)
	}

	/** 发送前预览收件人数（只算不发），前端据此做「全院 N 人」二次确认。 */
	fun previewRecipients(user: LoginUser, req: NoticeBroadcastRequest): NoticeRecipientsPreviewVo {
		val (scope, ward, emps) = validateBroadcast(user, req)
		val n = when (scope) {
			AppNoticeScopes.ALL -> repo.countClinicalUsers(user.empNo)
			AppNoticeScopes.WARD -> repo.countWardNurses(ward!!, user.empNo)
			else -> emps.size
		}
		return NoticeRecipientsPreviewVo(recipients = n, bulk = n >= 50)
	}

	/**
	 * 发送通知。
	 *
	 * 范围校验在服务端做（不依赖前端藏按钮）：
	 * - WARD/LIST 的 `wardCode` 必须落在发送人 dataScope 内；
	 * - ALL 需 `notice:send-all` 且 `dataScope.all`；
	 * - 内网量级低，不做发送限流（2026-11-24 决定）。
	 */
	@Transactional
	fun broadcast(user: LoginUser, req: NoticeBroadcastRequest): NoticeBroadcastVo {
		val (scope, ward, emps) = validateBroadcast(user, req)
		val actor = AuditActor(empNo = user.empNo, name = user.name)
		val level = AppNoticeLevels.normalize(req.level) ?: AppNoticeLevels.NORMAL
		// 只有重要通知才允许发往大屏；普通通知即使请求体带标记也强制归零
		val screenEnabled = AppNoticeLevels.isImportant(level) && req.screenEnabled
		val id = repo.insertNotice(
			title = req.title.trim(),
			content = req.content?.trim()?.ifBlank { null },
			bizType = null,
			bizRefId = null,
			wardCode = ward,
			planNo = null,
			scope = scope,
			actor = actor,
			level = level,
			screenEnabled = screenEnabled,
		)
		if (scope == AppNoticeScopes.LIST) {
			repo.addRecipients(id, emps)
		}
		val recipients = when (scope) {
			AppNoticeScopes.ALL -> repo.countClinicalUsers(user.empNo)
			AppNoticeScopes.WARD -> repo.countWardNurses(ward!!, user.empNo)
			else -> emps.size
		}
		pushNoticeSse(
			id,
			req.title,
			scope,
			if (scope == AppNoticeScopes.LIST) emps else null,
			null,
			level,
			"CREATE",
			ward,
			screenEnabled,
		)
		return NoticeBroadcastVo(id = id, recipients = recipients)
	}

	/** 撤回：发送人本人或全院管理员；已撤回返回 409。 */
	@Transactional
	fun withdraw(user: LoginUser, id: Long) {
		val row = repo.findById(id) ?: throw BizException.badRequest("通知不存在")
		val mine = row.createBy?.trim().equals(user.empNo.trim(), ignoreCase = true) == true
		val admin = user.hasPermission(PermissionCodes.NOTICE_SEND_ALL)
		if (!mine && !admin) throw BizException.forbidden("只有发送人或管理员可撤回")
		val n = repo.withdraw(id, user.empNo, Instant.now())
		if (n == 0) throw BizException.conflict("通知已撤回")
		pushNoticeSse(
			id,
			row.title,
			row.scope,
			null,
			row.bizType,
			row.level,
			"WITHDRAW",
			row.wardCode,
			row.screenEnabled,
		)
	}

	/** 我发出的通知（含撤回状态）。 */
	fun listSent(user: LoginUser): List<AppNoticeVo> =
		repo.listSentBy(user.empNo).map { toVo(it) }

	/**
	 * 回执：已读/已确认人数 + 已确认/未确认人员明细。
	 * LIST 有确定收件总数；WARD/ALL 的未确认名单按「当前在职、在范围内」的人计算，
	 * 已确认名单始终以 read 表实际回执为准（人员调岗不影响历史确认记录）。
	 */
	fun stats(user: LoginUser, id: Long): NoticeStatsVo {
		val row = repo.findById(id) ?: throw BizException.badRequest("通知不存在")
		val mine = row.createBy?.trim().equals(user.empNo.trim(), ignoreCase = true) == true
		if (!mine && !user.hasPermission(PermissionCodes.NOTICE_SEND_ALL)) {
			throw BizException.forbidden("只有发送人或管理员可查看回执")
		}
		val senderKey = row.createBy?.trim()?.uppercase().orEmpty()
		val expected = when (row.scope) {
			AppNoticeScopes.LIST -> repo.listRecipientUsers(id)
			AppNoticeScopes.WARD -> {
				val ward = row.wardCode?.trim().orEmpty()
				if (ward.isEmpty()) emptyList() else repo.listWardNurses(ward)
			}
			AppNoticeScopes.ALL -> repo.listClinicalUsers()
			else -> emptyList()
		}.filter { senderKey.isEmpty() || it.first.trim().uppercase() != senderKey }
		val expectedNames = expected.associate { it.first.trim().uppercase() to it.second }
		val receipts = repo.listReceipts(id)
		val receiptByEmp = receipts.associateBy { it.empNo.trim().uppercase() }
		val important = AppNoticeLevels.isImportant(row.level)
		val ackedRows = if (important) receipts.filter { it.ackAt != null } else emptyList()
		val pendingPairs = if (important) {
			expected.filter { receiptByEmp[it.first.trim().uppercase()]?.ackAt == null }
		} else {
			emptyList()
		}
		fun nameOf(empNo: String, fromDb: String?): String =
			fromDb?.takeIf { it.isNotBlank() }
				?: expectedNames[empNo.trim().uppercase()]
				?: empNo
		val ackedUsers = ackedRows.take(RECEIPT_LIMIT).map {
			NoticeReceiptUserVo(
				empNo = it.empNo,
				name = nameOf(it.empNo, it.name),
				at = it.ackAt?.let { ts -> dateTimeFmt.format(ts) },
			)
		}
		val pendingUsers = pendingPairs.take(RECEIPT_LIMIT).map { (empNo, name) ->
			NoticeReceiptUserVo(empNo = empNo, name = nameOf(empNo, name))
		}
		return NoticeStatsVo(
			id = id,
			level = row.level,
			scope = row.scope,
			total = if (row.scope == AppNoticeScopes.LIST) expected.size else null,
			read = repo.countRead(id),
			acked = repo.countAcked(id),
			ackedUsers = ackedUsers,
			pendingUsers = pendingUsers,
			pendingCount = pendingPairs.size,
			receiptTruncated = ackedRows.size > RECEIPT_LIMIT || pendingPairs.size > RECEIPT_LIMIT,
		)
	}

	/**
	 * 指定多人通知（正文一条 + recipient 多行）。
	 * [empNos] 空则不写。
	 */
	@Transactional
	fun publishToEmpNos(
		title: String,
		content: String?,
		bizType: String?,
		bizRefId: String?,
		wardCode: String?,
		planNo: String?,
		empNos: Collection<String>,
		actor: AuditActor,
		level: String = AppNoticeLevels.NORMAL,
	): Long? {
		val targets = empNos.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.uppercase() }
		if (targets.isEmpty()) return null
		val id = repo.insertNotice(
			title = title,
			content = content,
			bizType = bizType,
			bizRefId = bizRefId,
			wardCode = wardCode,
			planNo = planNo,
			scope = AppNoticeScopes.LIST,
			actor = actor,
			level = level,
		)
		repo.addRecipients(id, targets)
		pushNoticeSse(id, title, AppNoticeScopes.LIST, targets, bizType, level, "CREATE", wardCode)
		return id
	}

	/** 全员通知（正文一条，无 recipient）。 */
	@Transactional
	fun publishToAll(
		title: String,
		content: String?,
		bizType: String? = null,
		bizRefId: String? = null,
		wardCode: String? = null,
		planNo: String? = null,
		actor: AuditActor,
	): Long {
		val id = repo.insertNotice(
			title = title,
			content = content,
			bizType = bizType,
			bizRefId = bizRefId,
			wardCode = wardCode,
			planNo = planNo,
			scope = AppNoticeScopes.ALL,
			actor = actor,
		)
		pushNoticeSse(id, title, AppNoticeScopes.ALL, null, bizType, AppNoticeLevels.NORMAL, "CREATE", wardCode)
		return id
	}

	/** 质控检查开始：通知计划执行人（LIST 单人/可扩多人）。 */
	fun notifyQcCheckStart(
		planId: Long,
		planNo: String,
		planTitle: String,
		wardCode: String?,
		assigneeEmpNo: String?,
		actor: AuditActor,
	) {
		val emp = assigneeEmpNo?.trim()?.takeIf { it.isNotEmpty() } ?: return
		val title = "质控检查已开始"
		val content = buildString {
			append("「").append(planTitle.trim().ifBlank { planNo }).append("」")
			append("（").append(planNo.trim()).append("）已开始，请配合检查。")
		}
		publishToEmpNos(
			title = title,
			content = content,
			bizType = AppNoticeBizTypes.QC_CHECK_START,
			bizRefId = planId.toString(),
			wardCode = wardCode,
			planNo = planNo,
			empNos = listOf(emp),
			actor = actor,
		)
	}

	// ---- 校验 ----

	/** @return Triple(scope, wardCode, empNos) */
	private fun validateBroadcast(
		user: LoginUser,
		req: NoticeBroadcastRequest,
	): Triple<String, String?, List<String>> {
		val title = req.title.trim()
		if (title.isEmpty()) throw BizException.badRequest("标题不能为空")
		if (title.length > 200) throw BizException.badRequest("标题不能超过 200 字")
		if ((req.content?.trim()?.length ?: 0) > 1000) throw BizException.badRequest("正文不能超过 1000 字")
		val level = AppNoticeLevels.normalize(req.level)
			?: throw BizException.badRequest("level 仅支持 NORMAL / IMPORTANT")
		val scope = AppNoticeScopes.normalize(req.scope)
			?: throw BizException.badRequest("scope 仅支持 WARD / LIST / ALL")

		if (scope == AppNoticeScopes.ALL) {
			if (!user.hasPermission(PermissionCodes.NOTICE_SEND_ALL)) {
				throw BizException.forbidden("无全院发送权限")
			}
			if (!user.dataScope.all) throw BizException.forbidden("无全院数据范围")
			return Triple(scope, null, emptyList())
		}

		if (!user.hasPermission(PermissionCodes.NOTICE_SEND) &&
			!user.hasPermission(PermissionCodes.NOTICE_SEND_WARD)
		) {
			throw BizException.forbidden("无发送通知权限")
		}
		val ward = req.wardCode?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("scope=$scope 必须指定 wardCode")
		assertWardInScope(user, ward)

		if (scope == AppNoticeScopes.WARD) return Triple(scope, ward, emptyList())

		val self = user.empNo.trim().uppercase()
		val emps = req.empNos.map { it.trim() }
			.filter { it.isNotEmpty() }
			.distinctBy { it.uppercase() }
			.filter { it.uppercase() != self }
		if (emps.isEmpty()) throw BizException.badRequest("指定发送需至少一个收件人（不能只选自己）")
		if (emps.size > 200) throw BizException.badRequest("指定收件人不能超过 200 人")
		val inside = repo.countNursesInWard(ward, emps)
		if (inside != emps.size) {
			throw BizException.badRequest("收件人必须全部属于病区 $ward")
		}
		return Triple(scope, ward, emps)
	}

	/** 发送/查看校验：wardCode 必须落在本人数据范围解析出的可选病区内（与 [sendScope] 同源，含科室子病区）。 */
	private fun assertWardInScope(user: LoginUser, wardCode: String) {
		val ward = wardCode.trim()
		val scope = user.dataScope
		val allowed = repo.listWardOptionsFor(scope.all, scope.wards, scope.depts)
			.any { it.first.trim().equals(ward, ignoreCase = true) }
		if (!allowed) throw BizException.forbidden("无病区 $ward 的权限")
	}

	private fun pushNoticeSse(
		noticeId: Long,
		title: String,
		scope: String,
		empNos: Collection<String>?,
		bizType: String?,
		level: String,
		op: String,
		wardCode: String?,
		screenEnabled: Boolean = false,
	) {
		try {
			realtime.noticeChanged(
				noticeId = noticeId,
				op = op,
				title = title,
				scope = scope,
				empNos = empNos,
				bizType = bizType,
				level = level,
				wardCode = wardCode,
				screenEnabled = screenEnabled,
			)
		} catch (_: Exception) {
			// SSE 失败不影响落库
		}
	}

	private fun toVo(row: AppNoticeJdbcRepository.Row) = AppNoticeVo(
		id = row.id,
		title = row.title,
		content = row.content,
		bizType = row.bizType ?: "",
		bizRefId = row.bizRefId ?: "",
		wardCode = row.wardCode,
		planNo = row.planNo,
		scope = row.scope,
		level = row.level,
		screenEnabled = row.screenEnabled,
		read = row.readAt != null,
		ackAt = row.ackAt?.let { dateTimeFmt.format(it) },
		createTime = row.createTime?.let { dateTimeFmt.format(it) },
		createBy = row.createBy,
		createName = row.createName,
		withdrawn = row.withdrawnAt != null,
	)

	private companion object {
		/** 收件箱单页上限（含多取 1 条的余量，不超过仓储 100 的钳制） */
		const val MINE_PAGE_SIZE = 50
		const val RECEIPT_LIMIT = 50
	}
}
