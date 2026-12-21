package com.ljq.nursing.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "nursing.asr")
data class AsrProperties(
	/** 模型目录；空 = 不启用语音转写（接口返回明确错误），非空但缺文件 = 启动失败 */
	var modelDir: String = "",
	/** 空 = 引擎默认（CPU 一半，至少 2） */
	var threads: Int? = null,
	/** zh/en/ja/ko/yue/auto */
	var language: String = "auto",
	var maxAudioSeconds: Int = 60,
	var maxAudioBytes: Long = 10L * 1024 * 1024,
	var maxFields: Int = 50,
	var queueTimeoutMs: Long = 30_000,
)
