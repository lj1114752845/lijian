package com.ljq.nursing.modules.status.application

import com.ljq.nursing.config.NurseTaskRollProperties
import com.ljq.nursing.config.UploadProperties
import com.ljq.nursing.modules.nursetask.application.NurseTaskRollScheduler
import org.springframework.beans.factory.ObjectProvider
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * 根路径运行检测报告（纯文本）。业务启动探活用，不鉴权。
 * 配置项从 [Environment] 读取，避免构造器 `@Value` + Kotlin `val` 触发 final 字段反射告警。
 */
@Service
class StatusReportService(
	private val jdbc: JdbcTemplate,
	private val env: Environment,
	private val uploadProperties: UploadProperties,
	private val taskRollProperties: NurseTaskRollProperties,
	private val taskRollScheduler: ObjectProvider<NurseTaskRollScheduler>,
) {
	private val serverPort: Int
		get() = env.getProperty("server.port", Int::class.java, 8080)

	fun renderPlainText(): String {
		val lines = ArrayList<String>()
		val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
			.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX"))

		lines += "立健护理系统 · 运行检测"
		lines += "时间 $now"
		lines += "--------------------------------"
		lines += "[OK] 服务已启动（:${serverPort}）"

		lines += checkDatabase()
		lines += checkTaskRoll()
		lines += checkUploadDir()

		lines += "--------------------------------"
		val warn = lines.count { it.startsWith("[WARN]") }
		val fail = lines.count { it.startsWith("[FAIL]") }
		lines += when {
			fail > 0 -> "结论：有 $fail 项失败、$warn 项警告，请按上方排查"
			warn > 0 -> "结论：服务可用，有 $warn 项警告"
			else -> "结论：检测通过"
		}
		return lines.joinToString("\n") + "\n"
	}

	private fun checkDatabase(): String {
		return try {
			jdbc.queryForObject("SELECT 1", Int::class.java)
			"[OK] 数据库连接正常"
		} catch (ex: Exception) {
			"[FAIL] 数据库连接失败：${ex.javaClass.simpleName}"
		}
	}

	private fun checkTaskRoll(): String {
		if (!taskRollProperties.enabled) {
			return "[WARN] 任务滚动未启用"
		}
		val schedulerOn = taskRollScheduler.ifAvailable != null
		return if (schedulerOn) {
			"[OK] 任务滚动已启动"
		} else {
			"[WARN] 任务滚动配置为启用，但调度 Bean 未加载"
		}
	}

	private fun checkUploadDir(): String {
		val dir = Path.of(uploadProperties.dir.trim().ifBlank { "data/uploads" })
		return if (Files.isDirectory(dir)) {
			"[OK] 上传目录可用"
		} else {
			"[WARN] 上传目录尚不存在（首次上传时创建）"
		}
	}
}
