pluginManagement {
	repositories {
		maven("https://maven.aliyun.com/repository/gradle-plugin")
		maven("https://maven.aliyun.com/repository/public")
		gradlePluginPortal()
	}
	plugins {
		kotlin("jvm") version "2.3.21"
		kotlin("plugin.spring") version "2.3.21"
		id("org.springframework.boot") version "4.1.1"
		id("io.spring.dependency-management") version "1.1.7"
	}
}

rootProject.name = "nursing"

includeBuild("../his-api")
includeBuild("../his-mock-adapter")
includeBuild("../lijian-asr")
