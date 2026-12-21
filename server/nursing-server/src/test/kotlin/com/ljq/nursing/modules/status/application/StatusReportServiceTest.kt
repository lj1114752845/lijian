package com.ljq.nursing.modules.status.application

import com.ljq.nursing.config.NurseTaskRollProperties
import com.ljq.nursing.config.UploadProperties
import com.ljq.nursing.modules.nursetask.application.NurseTaskRollScheduler
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.beans.factory.ObjectProvider
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.file.Files
import java.nio.file.Path

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StatusReportServiceTest {

	@Mock
	lateinit var jdbc: JdbcTemplate

	@Mock
	lateinit var env: Environment

	@Mock
	lateinit var taskRollScheduler: ObjectProvider<NurseTaskRollScheduler>

	@Mock
	lateinit var scheduler: NurseTaskRollScheduler

	@TempDir
	lateinit var tmp: Path

	@BeforeEach
	fun stubEnv() {
		whenever(env.getProperty("spring.application.name", "nursing")).thenReturn("nursing")
		whenever(env.activeProfiles).thenReturn(arrayOf("mysql"))
		whenever(env.getProperty("server.port", Int::class.java, 8080)).thenReturn(8080)
	}

	@Test
	fun `happy path marks ok lines`() {
		whenever(jdbc.queryForObject(eq("SELECT 1"), eq(Int::class.java))).thenReturn(1)
		whenever(taskRollScheduler.ifAvailable).thenReturn(scheduler)

		val uploads = tmp.resolve("uploads")
		Files.createDirectories(uploads)

		val text = service(uploadDir = uploads.toString(), taskEnabled = true).renderPlainText()

		assertTrue(text.contains("[OK] 服务已启动"))
		assertTrue(text.contains("[OK] 数据库连接正常"))
		assertTrue(text.contains("[OK] 任务滚动已启动"))
		assertTrue(text.contains("结论：检测通过"))
	}

	@Test
	fun `db failure is FAIL and overall not pass`() {
		whenever(jdbc.queryForObject(eq("SELECT 1"), eq(Int::class.java)))
			.thenThrow(RuntimeException("refused"))
		whenever(taskRollScheduler.ifAvailable).thenReturn(null)

		val text = service(
			uploadDir = tmp.resolve("missing-uploads").toString(),
			taskEnabled = false,
		).renderPlainText()

		assertTrue(text.contains("[FAIL] 数据库连接失败"))
		assertTrue(text.contains("结论：有"))
	}

	private fun service(uploadDir: String, taskEnabled: Boolean): StatusReportService {
		return StatusReportService(
			jdbc = jdbc,
			env = env,
			uploadProperties = UploadProperties(dir = uploadDir),
			taskRollProperties = NurseTaskRollProperties(enabled = taskEnabled, fixedDelayMs = 120_000),
			taskRollScheduler = taskRollScheduler,
		)
	}
}
