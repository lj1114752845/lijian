package com.ljq.nursing.config

import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.nio.file.Paths

/** 把本地上传目录挂到 /uploads，供头像等静态访问。 */
@Configuration
class WebMvcConfig(
	private val uploadProperties: UploadProperties,
) : WebMvcConfigurer {
	override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
		val location = Paths.get(uploadProperties.dir).toAbsolutePath().normalize().toUri().toString()
		val pattern = "/uploads/" + "**"
		registry.addResourceHandler(pattern)
			.addResourceLocations(if (location.endsWith("/")) location else "$location/")
	}
}
