pluginManagement {
	repositories {
		maven("https://maven.aliyun.com/repository/gradle-plugin")
		maven("https://maven.aliyun.com/repository/public")
		gradlePluginPortal()
	}
	plugins {
		kotlin("jvm") version "2.3.21"
		kotlin("plugin.spring") version "2.3.21"
		id("io.spring.dependency-management") version "1.1.7"
	}
}

rootProject.name = "his-mock-adapter"

includeBuild("../his-api")
