package com.ljq.nursing.modules.upload.domain

/**
 * 上传资源类别（模块契约）。新增类别须同步白名单 / MIME / 大小限制。
 */
object UploadCategories {
	const val USER_AVATAR = "USER_AVATAR"
	const val DASH_EDU = "DASH_EDU"
	/** 不良事件整改完成照片 */
	const val QC_ADVERSE_PHOTO = "QC_ADVERSE_PHOTO"
	/** 不良事件整改完成视频 */
	const val QC_ADVERSE_VIDEO = "QC_ADVERSE_VIDEO"
	/** 不良事件整改完成附件 */
	const val QC_ADVERSE_FILE = "QC_ADVERSE_FILE"
	/** 移动端 Android APK（系统平台发版） */
	const val APP_APK = "APP_APK"

	val ALL: Set<String> = setOf(
		USER_AVATAR,
		DASH_EDU,
		QC_ADVERSE_PHOTO,
		QC_ADVERSE_VIDEO,
		QC_ADVERSE_FILE,
		APP_APK,
	)

	fun normalize(raw: String?): String =
		raw?.trim()?.uppercase().orEmpty().ifBlank { throw IllegalArgumentException("category 不能为空") }
}
