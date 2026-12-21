package com.ljq.nursing.modules.upload.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.config.UploadProperties
import com.ljq.nursing.modules.upload.api.dto.UploadResourceVo
import com.ljq.nursing.modules.upload.domain.UploadCategories
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.multipart.MultipartFile
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Service
class UploadResourceService(
	private val resources: UploadResourceJdbcRepository,
	private val uploadProperties: UploadProperties,
) {
	@Transactional
	fun upload(
		user: LoginUser,
		categoryRaw: String,
		file: MultipartFile,
		wardCode: String? = null,
		fileName: String? = null,
	): UploadResourceVo {
		val category = normalizeCategory(categoryRaw)
		assertCanUpload(user, category)
		if (file.isEmpty || file.size <= 0L) {
			throw BizException.badRequest("文件为空，请选择有效文件")
		}
		val rules = rulesOf(category)
		if (file.size > rules.maxBytes) {
			throw BizException.badRequest("文件不能超过 ${formatMb(rules.maxBytes)}")
		}
		val hinted = cleanFileName(fileName)
		val fromPart = cleanFileName(file.originalFilename)
		val original = hinted ?: fromPart ?: "file"
		val displayName = original.take(200)
		val mime = resolveMime(file, rules.allowedMime, displayName) ?: throw BizException.badRequest(rules.mimeHint)
		val ext = extensionOf(displayName, mime)
		val id = TimeOrderedUuid.next()
		// 磁盘用时间戳名防冲突；库表 fileName 仍记原名，给前端展示/下载用。
		val storedName = storedFileName(id, ext)
		val relative = relativePath(storedName)
		val root = rootDir()
		val absolute = root.resolve(relative).normalize()
		if (!absolute.startsWith(root)) throw BizException.badRequest("非法存储路径")
		Files.createDirectories(absolute.parent)
		file.inputStream.use { input -> Files.copy(input, absolute) }
		val sha = sha256Hex(absolute)
		val url = "/uploads/" + relative.replace('\\', '/')
		val actor = AuditActor.of(user)
		resources.insert(
			id = id,
			category = category,
			fileName = displayName,
			contentType = mime,
			sizeBytes = file.size,
			storagePath = relative.replace('\\', '/'),
			url = url,
			wardCode = wardCode?.trim()?.ifBlank { null },
			sha256 = sha,
			actor = actor,
		)
		return toVo(resources.findById(id)!!)
	}

	fun list(user: LoginUser, categoryRaw: String, wardCode: String?): List<UploadResourceVo> {
		val category = normalizeCategory(categoryRaw)
		assertCanRead(user, category)
		return resources.listByCategory(category, wardCode).map { toVo(it) }
	}

	fun get(user: LoginUser, id: String): UploadResourceVo {
		val row = resources.findById(id.trim()) ?: throw BizException.badRequest("资源不存在")
		assertCanRead(user, row.category)
		return toVo(row)
	}

	/** 按对外 URL 取资源（含库表原名 fileName，供展示）。 */
	fun getByUrl(user: LoginUser, url: String): UploadResourceVo {
		val u = normalizePublicUrl(url) ?: throw BizException.badRequest("非法 URL")
		val row = resources.findByUrl(u) ?: throw BizException.badRequest("资源不存在")
		assertCanRead(user, row.category)
		return toVo(row)
	}

	@Transactional
	fun delete(user: LoginUser, id: String): Boolean {
		val row = resources.findById(id.trim()) ?: throw BizException.badRequest("资源不存在")
		assertCanManage(user, row)
		resources.deleteById(row.id)
		deleteFileQuietly(row.storagePath)
		return true
	}

	/** 按对外 URL 删除（校验权限）。磁盘名改为时间戳后不能再从 URL 反解资源 id。 */
	@Transactional
	fun deleteByUrl(user: LoginUser, url: String): Boolean {
		val u = normalizePublicUrl(url) ?: throw BizException.badRequest("非法 URL")
		val row = resources.findByUrl(u) ?: throw BizException.badRequest("资源不存在")
		assertCanManage(user, row)
		resources.deleteById(row.id)
		deleteFileQuietly(row.storagePath)
		return true
	}

	/**
	 * 头像更换时清理旧文件：仅删除 [empNo] 本人上传的 USER_AVATAR 资源；
	 * 他人资源/非头像类别一律不动，防止借头像链路删除任意上传文件。
	 */
	@Transactional
	fun deleteOwnedAvatarByUrl(empNo: String, url: String?) {
		val row = findAvatarResourceOrNull(empNo, url) ?: return
		resources.deleteById(row.id)
		deleteFileQuietly(row.storagePath)
	}

	/** 校验 URL 指向 [empNo] 本人上传的头像资源；不存在/非头像/非本人返回 null。 */
	fun findAvatarResourceOrNull(empNo: String, url: String?): UploadResourceJdbcRepository.ResourceRow? {
		val u = normalizePublicUrl(url) ?: return null
		val row = resources.findByUrl(u) ?: return null
		if (row.category != UploadCategories.USER_AVATAR) return null
		if (row.createBy != empNo) return null
		return row
	}

	private fun normalizePublicUrl(url: String?): String? {
		val raw = url?.trim().orEmpty()
		if (raw.isEmpty()) return null
		val path = if (raw.startsWith("http://") || raw.startsWith("https://")) {
			try {
				java.net.URI(raw).path ?: raw
			} catch (_: Exception) {
				raw
			}
		} else {
			raw
		}
		val u = path.trim()
		return if (u.startsWith("/uploads/")) u else null
	}

	private fun normalizeCategory(raw: String): String {
		val category = try {
			UploadCategories.normalize(raw)
		} catch (_: IllegalArgumentException) {
			throw BizException.badRequest("category 不能为空")
		}
		if (category !in UploadCategories.ALL) {
			throw BizException.badRequest("category 须为 ${UploadCategories.ALL.joinToString(" / ")}")
		}
		return category
	}

	private fun assertCanUpload(user: LoginUser, category: String) {
		when (category) {
			UploadCategories.USER_AVATAR -> Unit
			UploadCategories.DASH_EDU -> {
				if (!user.hasPermission(PermissionCodes.EDU_MANAGE)) {
					throw BizException.forbidden("没有权限上传宣教资源")
				}
			}
			UploadCategories.QC_ADVERSE_PHOTO,
			UploadCategories.QC_ADVERSE_VIDEO,
			UploadCategories.QC_ADVERSE_FILE,
			-> assertClinicalOrQc(user)
			UploadCategories.APP_APK -> {
				if (!user.reserved && !user.hasPermission(PermissionCodes.PLAT_ACCESS)) {
					throw BizException.forbidden("没有权限上传 App 安装包")
				}
			}
			else -> throw BizException.forbidden("没有权限上传该类别资源")
		}
	}

	private fun assertCanRead(user: LoginUser, category: String) {
		when (category) {
			UploadCategories.USER_AVATAR -> Unit
			UploadCategories.DASH_EDU -> {
				// 大屏配置只读列表；上传/删除仍要 edu:manage
				if (!user.hasPermission(PermissionCodes.EDU_MANAGE) &&
					!user.hasPermission(PermissionCodes.DASH_VIEW)
				) {
					throw BizException.forbidden("没有权限查看宣教资源")
				}
			}
			UploadCategories.QC_ADVERSE_PHOTO,
			UploadCategories.QC_ADVERSE_VIDEO,
			UploadCategories.QC_ADVERSE_FILE,
			-> assertClinicalOrQc(user)
			UploadCategories.APP_APK -> {
				if (!user.reserved && !user.hasPermission(PermissionCodes.PLAT_ACCESS)) {
					throw BizException.forbidden("没有权限查看 App 安装包")
				}
			}
			else -> throw BizException.forbidden("没有权限查看该类别资源")
		}
	}

	private fun assertCanManage(user: LoginUser, row: UploadResourceJdbcRepository.ResourceRow) {
		when (row.category) {
			UploadCategories.USER_AVATAR -> {
				if (row.createBy != user.empNo && !user.reserved) {
					throw BizException.forbidden("只能删除本人头像资源")
				}
			}
			UploadCategories.DASH_EDU -> {
				if (!user.hasPermission(PermissionCodes.EDU_MANAGE)) {
					throw BizException.forbidden("没有权限删除该资源")
				}
			}
			UploadCategories.QC_ADVERSE_PHOTO,
			UploadCategories.QC_ADVERSE_VIDEO,
			UploadCategories.QC_ADVERSE_FILE,
			-> {
				if (row.createBy != user.empNo && !user.reserved) {
					throw BizException.forbidden("只能删除本人上传的整改材料")
				}
			}
			UploadCategories.APP_APK -> {
				if (!user.reserved && !user.hasPermission(PermissionCodes.PLAT_ACCESS)) {
					throw BizException.forbidden("没有权限删除 App 安装包")
				}
			}
			else -> throw BizException.forbidden("没有权限删除该资源")
		}
	}

	private fun rootDir(): Path =
		Path.of(uploadProperties.dir.trim().ifBlank { "data/uploads" }).toAbsolutePath().normalize()

	/** 落盘名：yyyyMMddHHmmss + 资源号末 6 位，避免同一秒重名。 */
	private fun storedFileName(id: String, ext: String): String {
		val stamp = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
			.withZone(ZoneId.of("Asia/Shanghai"))
			.format(java.time.Instant.now())
		val tail = id.filter { it.isLetterOrDigit() }.takeLast(6).ifBlank { "000000" }
		return "$stamp$tail$ext"
	}

	/** 各类文件同一天目录：data/uploads/yyyyMMdd/文件名。类别只记在资源表。 */
	private fun relativePath(storedName: String): String {
		val day = DateTimeFormatter.ofPattern("yyyyMMdd")
			.withZone(ZoneId.of("Asia/Shanghai"))
			.format(java.time.Instant.now())
		return "$day/$storedName"
	}

	private fun deleteFileQuietly(storagePath: String) {
		try {
			val path = rootDir().resolve(storagePath).normalize()
			if (path.startsWith(rootDir())) Files.deleteIfExists(path)
		} catch (_: Exception) {
			// ignore
		}
	}

	private fun toVo(row: UploadResourceJdbcRepository.ResourceRow) = UploadResourceVo(
		id = row.id,
		category = row.category,
		fileName = row.fileName,
		contentType = row.contentType,
		sizeBytes = row.sizeBytes,
		url = row.url,
		wardCode = row.wardCode,
		createTime = row.createTime?.toString(),
	)

	private data class CategoryRules(
		val maxBytes: Long,
		val allowedMime: Set<String>,
		val mimeHint: String,
	)

	private fun rulesOf(category: String): CategoryRules = when (category) {
		UploadCategories.USER_AVATAR -> CategoryRules(
			maxBytes = 2L * 1024 * 1024,
			allowedMime = IMAGE_MIME,
			mimeHint = "头像仅支持 jpg / png / webp / gif",
		)
		UploadCategories.DASH_EDU -> CategoryRules(
			maxBytes = 80L * 1024 * 1024,
			allowedMime = IMAGE_MIME + VIDEO_MIME,
			mimeHint = "宣教仅支持图片（jpg/png/webp/gif）或视频（mp4/webm）",
		)
		UploadCategories.QC_ADVERSE_PHOTO -> CategoryRules(
			maxBytes = 8L * 1024 * 1024,
			allowedMime = IMAGE_MIME,
			mimeHint = "照片仅支持 jpg / png / webp / gif",
		)
		UploadCategories.QC_ADVERSE_VIDEO -> CategoryRules(
			maxBytes = 80L * 1024 * 1024,
			allowedMime = VIDEO_MIME,
			mimeHint = "视频仅支持 mp4 / webm",
		)
		UploadCategories.QC_ADVERSE_FILE -> CategoryRules(
			maxBytes = 20L * 1024 * 1024,
			allowedMime = IMAGE_MIME + FILE_MIME,
			mimeHint = "附件支持图片、pdf、办公文档、txt、csv、zip",
		)
		UploadCategories.APP_APK -> CategoryRules(
			maxBytes = 150L * 1024 * 1024,
			allowedMime = APK_MIME,
			mimeHint = "仅支持 Android APK（.apk）",
		)
		else -> throw BizException.badRequest("未知 category")
	}

	private fun cleanFileName(raw: String?): String? {
		val name = raw?.substringAfterLast('/')?.substringAfterLast('\\')?.trim().orEmpty()
		return name.ifBlank { null }
	}

	private fun resolveMime(file: MultipartFile, allowed: Set<String>, fileName: String): String? {
		val declared = file.contentType
			?.substringBefore(';')
			?.trim()
			?.lowercase(Locale.ROOT)
			.orEmpty()
		val generic = declared.isEmpty() ||
			declared == "application/octet-stream" ||
			declared == "application/x-msdownload" ||
			declared == "binary/octet-stream"
		if (!generic && declared in allowed) return declared
		val byExt = mimeByExtension(fileName.lowercase(Locale.ROOT))
		if (byExt != null && byExt in allowed) return byExt
		return declared.takeIf { it in allowed }
	}

	private fun mimeByExtension(name: String): String? = when {
		name.endsWith(".jpg") || name.endsWith(".jpeg") -> "image/jpeg"
		name.endsWith(".png") -> "image/png"
		name.endsWith(".webp") -> "image/webp"
		name.endsWith(".gif") -> "image/gif"
		name.endsWith(".mp4") -> "video/mp4"
		name.endsWith(".webm") -> "video/webm"
		name.endsWith(".pdf") -> "application/pdf"
		name.endsWith(".doc") -> "application/msword"
		name.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
		name.endsWith(".xls") -> "application/vnd.ms-excel"
		name.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
		name.endsWith(".ppt") -> "application/vnd.ms-powerpoint"
		name.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
		name.endsWith(".txt") -> "text/plain"
		name.endsWith(".csv") -> "text/csv"
		name.endsWith(".zip") -> "application/zip"
		name.endsWith(".rar") -> "application/vnd.rar"
		name.endsWith(".7z") -> "application/x-7z-compressed"
		name.endsWith(".apk") -> "application/vnd.android.package-archive"
		else -> null
	}

	private fun extensionOf(fileName: String, mime: String): String {
		val fromName = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
		if (fromName in setOf(
				"jpg", "jpeg", "png", "webp", "gif", "mp4", "webm",
				"pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
				"txt", "csv", "zip", "rar", "7z", "apk",
			)
		) {
			return ".$fromName"
		}
		return when (mime) {
			"image/jpeg" -> ".jpg"
			"image/png" -> ".png"
			"image/webp" -> ".webp"
			"image/gif" -> ".gif"
			"video/mp4" -> ".mp4"
			"video/webm" -> ".webm"
			"application/pdf" -> ".pdf"
			"application/msword" -> ".doc"
			"application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> ".docx"
			"application/vnd.ms-excel" -> ".xls"
			"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> ".xlsx"
			"application/vnd.android.package-archive" -> ".apk"
			else -> ""
		}
	}

	private fun sha256Hex(path: Path): String {
		val digest = MessageDigest.getInstance("SHA-256")
		Files.newInputStream(path).use { input ->
			val buf = ByteArray(8192)
			while (true) {
				val n = input.read(buf)
				if (n <= 0) break
				digest.update(buf, 0, n)
			}
		}
		return digest.digest().joinToString("") { "%02x".format(it) }
	}

	private fun assertClinicalOrQc(user: LoginUser) {
		if (user.reserved) return
		if (user.hasPermission(PermissionCodes.CLINICAL_QC_CHECK)) return
		if (user.hasPermission(PermissionCodes.QC_ADVERSE_VIEW)) return
		throw BizException.forbidden("没有权限上传整改材料")
	}

	private fun formatMb(bytes: Long): String {
		val mb = bytes / (1024.0 * 1024.0)
		return if (mb >= 1) "${mb.toInt()}MB" else "${bytes}B"
	}

	companion object {
		private val IMAGE_MIME = setOf("image/jpeg", "image/png", "image/webp", "image/gif")
		private val VIDEO_MIME = setOf("video/mp4", "video/webm")
		private val FILE_MIME = setOf(
			"application/pdf",
			"application/msword",
			"application/vnd.ms-word",
			"application/vnd.openxmlformats-officedocument.wordprocessingml.document",
			"application/vnd.ms-excel",
			"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
			"application/vnd.ms-powerpoint",
			"application/vnd.openxmlformats-officedocument.presentationml.presentation",
			"text/plain",
			"text/csv",
			"application/zip",
			"application/vnd.rar",
			"application/x-rar-compressed",
			"application/x-7z-compressed",
		)
		/** 浏览器常报 octet-stream，靠 .apk 扩展名回落（见 mimeByExtension） */
		private val APK_MIME = setOf("application/vnd.android.package-archive")
	}
}
