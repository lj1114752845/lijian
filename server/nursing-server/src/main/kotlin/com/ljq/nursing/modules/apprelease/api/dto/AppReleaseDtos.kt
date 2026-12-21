package com.ljq.nursing.modules.apprelease.api.dto

data class AppReleaseVo(
	val id: Long,
	val appId: String,
	val platform: String,
	val versionName: String,
	val versionCode: Int,
	val forceUpdate: Boolean,
	val apkUrl: String,
	val changelog: String?,
	val published: Boolean,
	val publishedAt: String?,
	val createTime: String?,
	val createName: String?,
	val updateTime: String?,
)

data class UpsertAppReleaseRequest(
	val appId: String,
	val platform: String? = "ANDROID",
	val versionName: String,
	val versionCode: Int,
	val forceUpdate: Boolean = false,
	val apkUrl: String,
	val changelog: String? = null,
	/** true=保存并发布；false=草稿 */
	val publish: Boolean = false,
)

/** App 端 latest：无更新时 data=null。 */
data class AppReleaseLatestVo(
	val appId: String,
	val platform: String,
	val versionName: String,
	val versionCode: Int,
	val forceUpdate: Boolean,
	val apkUrl: String,
	val changelog: String?,
)
