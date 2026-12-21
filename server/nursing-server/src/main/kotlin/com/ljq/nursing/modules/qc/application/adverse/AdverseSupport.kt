package com.ljq.nursing.modules.qc.application.adverse

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog
import com.ljq.nursing.modules.qc.domain.AdverseEventSeverity
import com.ljq.nursing.modules.qc.domain.AdverseEventStatus
import com.ljq.nursing.modules.qc.domain.AdverseOccurrenceKind
import com.ljq.nursing.modules.qc.infra.AdverseActionJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.user.application.UserService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 不良事件跨子服务共享：行加载、权限、组织/就诊解析、类型校验与实时通知。 */
@Component
class AdverseSupport(
	private val repo: AdverseEventJdbcRepository,
	private val actionRepo: AdverseActionJdbcRepository,
	private val depts: DeptJdbcRepository,
	private val beds: BedJdbcRepository,
	private val userService: UserService,
	private val realtime: RealtimePublisher,
	private val eventTypes: AdverseEventTypeCatalog,
) {
	private val zone = ZoneId.of("Asia/Shanghai")
	private val occurredFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

	data class VisitSnapshot(
		val cureNo: String?,
		val wardCode: String?,
		val deptCode: String?,
		val patientName: String?,
		val bedNo: String?,
	)

	fun resolveVisitSnapshot(
		cureNo: String?,
		wardCode: String?,
		patientName: String?,
		bedNo: String?,
		deptCode: String?,
	): VisitSnapshot {
		val cure = cureNo?.trim()?.ifBlank { null }
		val visit = cure?.let { beds.findOnBedVisitByCureNo(it) }
		return VisitSnapshot(
			cureNo = cure,
			wardCode = wardCode?.trim()?.ifBlank { null } ?: visit?.wardCode?.trim()?.ifBlank { null },
			deptCode = deptCode?.trim()?.ifBlank { null }
				?: visit?.deptCode?.trim()?.ifBlank { null }
				?: visit?.wardDeptCode?.trim()?.ifBlank { null },
			patientName = patientName?.trim()?.ifBlank { null } ?: visit?.patientName?.trim()?.ifBlank { null },
			bedNo = bedNo?.trim()?.ifBlank { null } ?: visit?.bedNo?.trim()?.ifBlank { null },
		)
	}

	fun requireStatus(raw: String?): AdverseEventStatus {
		val code = raw?.trim().orEmpty()
		return AdverseEventStatus.fromCode(code)
			?: throw BizException.conflict("事件状态异常${if (code.isEmpty()) "" else "：$code"}")
	}

	fun requireRow(id: Long): AdverseEventJdbcRepository.Row {
		return repo.findById(id) ?: throw BizException.badRequest("不良事件不存在")
	}

	fun requireOwnReport(user: LoginUser, id: Long): AdverseEventJdbcRepository.Row {
		val row = requireRow(id)
		if (!user.reserved && !row.reporterEmpNo.equals(user.empNo, ignoreCase = true)) {
			throw BizException.forbidden("只能查看本人上报的事件")
		}
		return row
	}

	/** 上报人看自己的单，或质控数据范围内可读。 */
	fun assertOwnOrReadable(user: LoginUser, row: AdverseEventJdbcRepository.Row) {
		if (user.reserved || row.reporterEmpNo.equals(user.empNo, ignoreCase = true)) return
		assertReadable(user, row)
	}

	fun notifyAdverse(row: AdverseEventJdbcRepository.Row, op: String) {
		try {
			realtime.adverseChanged(
				wardCode = row.wardCode,
				cureNo = row.cureNo,
				op = op,
				eventId = row.id,
				eventNo = row.eventNo,
				reporterEmpNo = row.reporterEmpNo,
			)
		} catch (_: Exception) {
			// 实时通知失败不影响主事务
		}
	}

	fun requireAction(actionId: Long, eventId: Long): AdverseActionJdbcRepository.Row {
		val action = actionRepo.findById(actionId) ?: throw BizException.badRequest("整改措施不存在")
		if (action.eventId != eventId) {
			throw BizException.badRequest("整改措施不属于该事件")
		}
		return action
	}

	fun assertReadable(user: LoginUser, row: AdverseEventJdbcRepository.Row) {
		if (user.reserved || user.dataScope.all) return
		val wards = user.dataScope.wards.map { it.uppercase() }.toSet()
		val depts = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wards.isEmpty() && depts.isEmpty()) {
			throw BizException.forbidden("无权查看该事件")
		}
		val wardOk = row.wardCode != null && row.wardCode.uppercase() in wards
		val deptOk = row.deptCode != null && row.deptCode.uppercase() in depts
		if (!wardOk && !deptOk) {
			throw BizException.forbidden("无权查看该事件")
		}
	}

	fun resolveOrgCodes(
		user: LoginUser,
		wardCodeRaw: String?,
		deptCodeRaw: String?,
	): Pair<String?, String?> {
		var ward = wardCodeRaw?.trim()?.ifBlank { null }
		var dept = deptCodeRaw?.trim()?.ifBlank { null }
		if (ward == null && dept == null && user.defaultDeptId != null) {
			val d = depts.findById(user.defaultDeptId)
			if (d != null) {
				when (d.type.uppercase()) {
					"WARD" -> {
						ward = d.code
						dept = d.parentId?.let { depts.findById(it)?.code }
					}
					"DEPT" -> dept = d.code
				}
			}
		}
		return ward to dept
	}

	fun requireType(raw: String): AdverseEventTypeCatalog.Ref =
		eventTypes.requireEnabled(raw)

	fun requireSeverity(raw: String): AdverseEventSeverity {
		return AdverseEventSeverity.fromCode(raw) ?: throw BizException.badRequest("事件等级不正确")
	}

	fun resolveOccurrenceKind(raw: String?, severity: AdverseEventSeverity): AdverseOccurrenceKind {
		if (raw.isNullOrBlank()) return AdverseOccurrenceKind.defaultForSeverity(severity)
		return AdverseOccurrenceKind.fromCode(raw)
			?: throw BizException.badRequest("发生分类不正确")
	}

	fun parseOccurredAt(raw: String): Instant {
		val text = raw.trim()
		if (text.isEmpty()) throw BizException.badRequest("请填写发生时间")
		return try {
			if (text.endsWith("Z") || text.contains('+') || (text.count { it == 'T' } == 1 && text.length > 19)) {
				Instant.parse(text)
			} else {
				val normalized = text.replace('T', ' ')
				val withSeconds = when {
					normalized.length >= 19 -> normalized.take(19)
					normalized.length == 16 -> "$normalized:00"
					else -> normalized
				}
				LocalDateTime.parse(withSeconds, occurredFmt).atZone(zone).toInstant()
			}
		} catch (_: DateTimeParseException) {
			throw BizException.badRequest("发生时间格式不正确，应为 yyyy-MM-dd HH:mm")
		}
	}
}