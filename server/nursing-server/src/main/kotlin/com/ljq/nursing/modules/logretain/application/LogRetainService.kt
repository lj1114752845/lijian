package com.ljq.nursing.modules.logretain.application
import com.ljq.nursing.config.NightJobProperties
import com.ljq.nursing.modules.logretain.infra.LogRetainJdbcRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * 夜间时段任务（同一 cron）：超过各自 retain-days 的记录一次删掉。
 */
@Service
class LogRetainService(
	private val props: NightJobProperties,
	private val repo: LogRetainJdbcRepository,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	data class RetainReport(
		val inboundDeleted: Int = 0,
		val outboundDeleted: Int = 0,
		val loginDeleted: Int = 0,
		val refreshDeleted: Int = 0,
	) {
		val total: Int get() = inboundDeleted + outboundDeleted + loginDeleted + refreshDeleted
	}

	fun retainNow(now: Instant = Instant.now()): RetainReport {
		val logTask = props.logRetain
		val inbound: Int
		val outbound: Int
		if (logTask.enabled) {
			val cutoff = now.minus(logTask.retainDays.coerceAtLeast(1).toLong(), ChronoUnit.DAYS)
			inbound = repo.deleteInboundOlderThan(cutoff)
			outbound = repo.deleteOutboundOlderThan(cutoff)
		} else {
			inbound = 0
			outbound = 0
		}
		val loginTask = props.loginLog
		val login = if (loginTask.enabled) {
			val loginCutoff = now.minus(loginTask.retainDays.coerceAtLeast(1).toLong(), ChronoUnit.DAYS)
			repo.deleteLoginOlderThan(loginCutoff)
		} else {
			0
		}
		val refreshTask = props.refreshToken
		val refresh = if (refreshTask.enabled) {
			val refreshCutoff = now.minus(refreshTask.retainDays.coerceAtLeast(1).toLong(), ChronoUnit.DAYS)
			repo.deleteRefreshTokenOlderThan(refreshCutoff)
		} else {
			0
		}
		val report = RetainReport(inbound, outbound, login, refresh)
		if (report.total > 0) {
			log.info(
				"夜间清理完成 inbound={} outbound={} login={} refresh={}",
				report.inboundDeleted,
				report.outboundDeleted,
				report.loginDeleted,
				report.refreshDeleted,
			)
		}
		return report
	}
}
