package com.ljq.nursing.config

import org.springframework.boot.context.properties.ConfigurationProperties

/** 本地上传目录；头像等静态文件落盘路径。 */
@ConfigurationProperties(prefix = "nursing.upload")
data class UploadProperties(
	/** 相对或绝对目录，默认项目下 data/uploads */
	var dir: String = "data/uploads",
)
