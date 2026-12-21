package com.ljq.nursing.modules.notice.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.notice.api.dto.AppNoticeMineVo
import com.ljq.nursing.modules.notice.api.dto.AppNoticeVo
import com.ljq.nursing.modules.notice.api.dto.NoticeBroadcastRequest
import com.ljq.nursing.modules.notice.api.dto.NoticeBroadcastVo
import com.ljq.nursing.modules.notice.api.dto.NoticeRecipientVo
import com.ljq.nursing.modules.notice.api.dto.NoticeRecipientsPreviewVo
import com.ljq.nursing.modules.notice.api.dto.NoticeSendScopeVo
import com.ljq.nursing.modules.notice.api.dto.NoticeStatsVo
import com.ljq.nursing.modules.notice.application.AppNoticeService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.AuthCookies
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 院内通知：收件箱（登录即可）+ 发送/撤回/回执（独立权限）。 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/notices")
class AppNoticeController(
	private val service: AppNoticeService,
) {
	/**
	 * 收件箱（游标分页）。`wardCode` 传当前工作病区才能收到 WARD 通知；不传只看 ALL/LIST（向后兼容）。
	 * `limit` 页大小（默认 50，上限 50）；`beforeId` 传上一页最后一条 id 取更早一页；响应 `hasMore`。
	 */
	@GetMapping("/mine")
	@PreAuthorize("isAuthenticated()")
	fun mine(
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) limit: Int?,
		@RequestParam(required = false) beforeId: Long?,
		@RequestParam(required = false) forScreen: Boolean?,
		request: HttpServletRequest,
	): ApiResult<AppNoticeMineVo> {
		val screenOnly = forScreen == true || isDashClient(request)
		return ApiResult.ok(
			service.listMine(SecurityUsers.require(), wardCode, limit ?: 50, beforeId, screenOnly),
		)
	}

	/** 待确认的重要消息（强制弹窗队列）。大屏只取勾选「发往大屏」的通知。 */
	@GetMapping("/pending-ack")
	@PreAuthorize("isAuthenticated()")
	fun pendingAck(
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) forScreen: Boolean?,
		request: HttpServletRequest,
	): ApiResult<List<AppNoticeVo>> {
		val screenOnly = forScreen == true || isDashClient(request)
		return ApiResult.ok(service.listPendingAck(SecurityUsers.require(), wardCode, screenOnly))
	}

	@PostMapping("/{id}/read")
	@PreAuthorize("isAuthenticated()")
	fun read(
		@PathVariable id: Long,
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) forScreen: Boolean?,
		request: HttpServletRequest,
	): ApiResult<Unit> {
		service.markRead(SecurityUsers.require(), id, wardCode, forScreen == true || isDashClient(request))
		return ApiResult.ok(message = "已读")
	}

	/** 重要消息确认（不可关闭的弹窗唯一出口）；幂等。 */
	@PostMapping("/{id}/ack")
	@PreAuthorize("isAuthenticated()")
	fun ack(
		@PathVariable id: Long,
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) forScreen: Boolean?,
		request: HttpServletRequest,
	): ApiResult<Map<String, String>> {
		val at = service.ack(SecurityUsers.require(), id, wardCode, forScreen == true || isDashClient(request))
		return ApiResult.ok(mapOf("ackAt" to at), message = "已确认")
	}

	@PostMapping("/read-all")
	@PreAuthorize("isAuthenticated()")
	fun readAll(@RequestParam(required = false) wardCode: String?): ApiResult<Unit> {
		service.markAllRead(SecurityUsers.require(), wardCode)
		return ApiResult.ok(message = "已全部标为已读")
	}

	/** 我可发送的范围（病区下拉 + 全院开关）。 */
	@GetMapping("/send-scope")
	@PreAuthorize(
		"hasAnyAuthority('${PermissionCodes.NOTICE_SEND}','${PermissionCodes.NOTICE_SEND_WARD}','${PermissionCodes.NOTICE_SEND_ALL}')",
	)
	fun sendScope(): ApiResult<NoticeSendScopeVo> {
		return ApiResult.ok(service.sendScope(SecurityUsers.require()))
	}

	/** 「指定人员」下拉候选：本病区在职护士。 */
	@GetMapping("/recipients/candidates")
	@PreAuthorize(
		"hasAnyAuthority('${PermissionCodes.NOTICE_SEND}','${PermissionCodes.NOTICE_SEND_WARD}','${PermissionCodes.NOTICE_SEND_ALL}')",
	)
	fun candidates(@RequestParam(required = false) wardCode: String?): ApiResult<List<NoticeRecipientVo>> {
		return ApiResult.ok(service.listRecipientCandidates(SecurityUsers.require(), wardCode))
	}

	/** 发送前预览收件人数（只算不发）。 */
	@PostMapping("/recipients/preview")
	@PreAuthorize(
		"hasAnyAuthority('${PermissionCodes.NOTICE_SEND}','${PermissionCodes.NOTICE_SEND_WARD}','${PermissionCodes.NOTICE_SEND_ALL}')",
	)
	fun preview(@RequestBody req: NoticeBroadcastRequest): ApiResult<NoticeRecipientsPreviewVo> {
		return ApiResult.ok(service.previewRecipients(SecurityUsers.require(), req))
	}

	/** 发送通知：范围由服务端强校验，越范围 403；内网量级低，不限流。 */
	@PostMapping("/broadcast")
	@PreAuthorize(
		"hasAnyAuthority('${PermissionCodes.NOTICE_SEND}','${PermissionCodes.NOTICE_SEND_WARD}','${PermissionCodes.NOTICE_SEND_ALL}')",
	)
	fun broadcast(@RequestBody req: NoticeBroadcastRequest): ApiResult<NoticeBroadcastVo> {
		return ApiResult.ok(service.broadcast(SecurityUsers.require(), req), message = "已发送")
	}

	/** 撤回：发送人本人或全院管理员。 */
	@PostMapping("/{id}/withdraw")
	@PreAuthorize("isAuthenticated()")
	fun withdraw(@PathVariable id: Long): ApiResult<Unit> {
		service.withdraw(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已撤回")
	}

	/** 我发出的通知（含撤回状态）。 */
	@GetMapping("/sent")
	@PreAuthorize(
		"hasAnyAuthority('${PermissionCodes.NOTICE_SEND}','${PermissionCodes.NOTICE_SEND_WARD}','${PermissionCodes.NOTICE_SEND_ALL}')",
	)
	fun sent(): ApiResult<List<AppNoticeVo>> {
		return ApiResult.ok(service.listSent(SecurityUsers.require()))
	}

	/** 回执统计（已读/已确认/未确认名单）。 */
	@GetMapping("/{id}/stats")
	@PreAuthorize("isAuthenticated()")
	fun stats(@PathVariable id: Long): ApiResult<NoticeStatsVo> {
		return ApiResult.ok(service.stats(SecurityUsers.require(), id))
	}

	/** 大屏通道（DASH）只取勾选「发往大屏」的通知；护士 PC / App 不受影响。 */
	private fun isDashClient(request: HttpServletRequest): Boolean =
		request.getHeader(AuthCookies.CHANNEL_HEADER)
			?.trim()
			?.equals("DASH", ignoreCase = true) == true
}
