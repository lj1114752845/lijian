package com.ljq.nursing.modules.notice.api.dto

data class AppNoticeVo(
	val id: Long,
	val title: String,
	val content: String?,
	val bizType: String,
	val bizRefId: String,
	val wardCode: String?,
	val planNo: String?,
	val scope: String = "",
	/** NORMAL 普通 / IMPORTANT 重要（重要消息需 ack） */
	val level: String = "NORMAL",
	/** 是否发往大屏；仅 DASH 客户端按此过滤 */
	val screenEnabled: Boolean = false,
	val read: Boolean,
	/** 重要消息确认时间；普通消息或未确认恒为 null */
	val ackAt: String? = null,
	val createTime: String?,
	val createBy: String? = null,
	val createName: String? = null,
	/** 已发送列表用：是否已撤回 */
	val withdrawn: Boolean = false,
)

data class AppNoticeMineVo(
	val unreadCount: Int,
	/** 未确认的重要消息数；客户端据此显示「待确认 N」并拉起弹窗 */
	val pendingAckCount: Int = 0,
	val items: List<AppNoticeVo>,
	/** 是否还有更早的一页（客户端滚到底用最后一条 id 作 beforeId 续拉） */
	val hasMore: Boolean = false,
)

/** 发送请求。scope=WARD 需 wardCode；LIST 需 wardCode+empNos；ALL 仅需并发权限。 */
data class NoticeBroadcastRequest(
	val title: String = "",
	val content: String? = null,
	val level: String = "NORMAL",
	val scope: String = "WARD",
	val wardCode: String? = null,
	val empNos: List<String> = emptyList(),
	/** 是否发往大屏；默认 false，仅护士端可见 */
	val screenEnabled: Boolean = false,
)

data class NoticeBroadcastVo(
	val id: Long,
	/** 实际收件人数（LIST 为写行数；WARD 为病区护士数；ALL 为全院账号数） */
	val recipients: Int,
)

data class NoticeRecipientsPreviewVo(
	val recipients: Int,
	/** 收件人过多时前端需高亮二次确认 */
	val bulk: Boolean,
)

/** 「指定人员」下拉候选：本病区在职护士。 */
data class NoticeRecipientVo(
	val empNo: String,
	val name: String,
)

/** 我可发送的范围：`all=true` 时可全员群发；[wards] 为可选择的病区（含名称）。 */
data class NoticeSendScopeVo(
	val all: Boolean,
	val wards: List<NoticeWardVo>,
)

data class NoticeWardVo(
	val code: String,
	val name: String,
)

/** 回执明细中的一个人：姓名 + 工号 + 确认/阅读时间。 */
data class NoticeReceiptUserVo(
	val empNo: String,
	val name: String,
	/** 已确认列表为确认时间；未确认列表恒 null */
	val at: String? = null,
)

data class NoticeStatsVo(
	val id: Long,
	val level: String,
	val scope: String,
	/** LIST 才有确定总数；WARD/ALL 返回 null（收件人随人员变动） */
	val total: Int? = null,
	val read: Int,
	val acked: Int,
	/** 已确认人员（仅 IMPORTANT，按确认时间升序，最多 50 人） */
	val ackedUsers: List<NoticeReceiptUserVo> = emptyList(),
	/** 未确认人员（仅 IMPORTANT；按当前在职收件范围计算，最多 50 人） */
	val pendingUsers: List<NoticeReceiptUserVo> = emptyList(),
	/** 未确认实际人数（不受 50 人展示上限影响） */
	val pendingCount: Int = 0,
	/** 名单被截断（实际人数超过展示上限） */
	val receiptTruncated: Boolean = false,
)
