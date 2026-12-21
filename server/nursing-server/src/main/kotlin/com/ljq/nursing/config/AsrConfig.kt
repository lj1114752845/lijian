package com.ljq.nursing.config

import com.ljq.nursing.common.asr.AsrEngine
import com.ljq.nursing.common.asr.DisabledAsrEngine
import com.ljq.nursing.common.asr.SenseVoiceAsrEngine
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.nio.file.Path

@Configuration
class AsrConfig(
	private val props: AsrProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	@Bean(destroyMethod = "close")
	fun asrEngine(): AsrEngine {
		val dir = props.modelDir.trim()
		if (dir.isEmpty()) {
			log.warn("nursing.asr.model-dir 未配置，语音转写接口暂不可用")
			return DisabledAsrEngine()
		}
		return SenseVoiceAsrEngine(Path.of(dir), props.threads, props.language)
	}
}
