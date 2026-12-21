package com.ljq.nursing.modules.logretain.application
import com.ljq.nursing.config.NightJobProperties
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(prefix = "nursing.night", name = ["enabled"], havingValue = "true", matchIfMissing = true)
class NightJobScheduler(
	private val service: LogRetainService,
	private val props: NightJobProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	@Scheduled(cron = "\${nursing.night.cron:0 0 2 * *?}", zone = "\${nursing.night.zone:Asia/Shanghai}")
	fun onSchedule() {
		try {
			val r = service.retainNow()
			if (r.total > 0) {
				log.info("夜间任务完成 total={} cron={}", r.total, props.cron)
			}
		} catch (ex: Exception) {
			log.warn("夜间任务失败: {}", ex.message)
		}
	}
}
