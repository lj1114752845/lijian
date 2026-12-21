package com.ljq.nursing.modules.apprelease.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.apprelease.api.dto.AppReleaseLatestVo
import com.ljq.nursing.modules.apprelease.api.dto.AppReleaseVo
import com.ljq.nursing.modules.apprelease.api.dto.UpsertAppReleaseRequest
import com.ljq.nursing.modules.apprelease.domain.AppReleaseIds
import com.ljq.nursing.modules.apprelease.infra.AppReleaseJdbcRepository
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Service
class AppReleaseService(
	private val repo: AppReleaseJdbcRepository,
) {
	private val zone = ZoneId.of("Asia/Shanghai")
	private val dtFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

	fun list(user: LoginUser): List<AppReleaseVo> {
		requirePlat(user)
		return repo.listAll().map { toVo(it) }
	}

	fun latest(appIdRaw: String?, platformRaw: String?): AppReleaseLatestVo? {
		val appId = try {
			AppReleaseIds.normalizeAppId(appIdRaw)
		} catch (_: IllegalArgumentException) {
			throw BizException.badRequest("appId 无效")
		}
		val platform = try {
			AppReleaseIds.normalizePlatform(platformRaw)
		} catch (_: IllegalArgumentException) {
			throw BizException.badRequest("platform 无效")
		}
		val row = repo.findLatestPublished(appId, platform) ?: return null
		return AppReleaseLatestVo(
			appId = row.appId,
			platform = row.platform,
			versionName = row.versionName,
			versionCode = row.versionCode,
			forceUpdate = row.forceUpdate == 1,
			apkUrl = row.apkUrl,
			changelog = row.changelog,
		)
	}

	@Transactional
	fun create(user: LoginUser, request: UpsertAppReleaseRequest): Long {
		requirePlat(user)
		val (appId, platform, versionName, versionCode, apkUrl, changelog) = validateBody(request)
		val actor = AuditActor.of(user)
		try {
			return repo.insert(
				appId = appId,
				platform = platform,
				versionName = versionName,
				versionCode = versionCode,
				forceUpdate = request.forceUpdate,
				apkUrl = apkUrl,
				changelog = changelog,
				published = request.publish,
				actor = actor,
			)
		} catch (_: DuplicateKeyException) {
			throw BizException.conflict("该 App 已存在 versionCode=$versionCode")
		}
	}

	@Transactional
	fun update(user: LoginUser, id: Long, request: UpsertAppReleaseRequest): Unit {
		requirePlat(user)
		val row = repo.findById(id) ?: throw BizException.badRequest("发版记录不存在")
		val (_, _, versionName, versionCode, apkUrl, changelog) = validateBody(request)
		if (versionCode != row.versionCode) {
			throw BizException.badRequest("versionCode 不可修改，请新建发版")
		}
		if (request.appId.trim() != row.appId ||
			AppReleaseIds.normalizePlatform(request.platform) != row.platform
		) {
			throw BizException.badRequest("appId / platform 不可修改")
		}
		val n = repo.update(
			id = id,
			versionName = versionName,
			forceUpdate = request.forceUpdate,
			apkUrl = apkUrl,
			changelog = changelog,
			published = request.publish,
			actor = AuditActor.of(user),
		)
		if (n <= 0) throw BizException.badRequest("更新失败")
	}

	@Transactional
	fun publish(user: LoginUser, id: Long, published: Boolean) {
		requirePlat(user)
		val row = repo.findById(id) ?: throw BizException.badRequest("发版记录不存在")
		if (published && row.apkUrl.isBlank()) {
			throw BizException.badRequest("请先上传 APK")
		}
		val n = repo.setPublished(id, published, AuditActor.of(user))
		if (n <= 0) throw BizException.badRequest("操作失败")
	}

	@Transactional
	fun delete(user: LoginUser, id: Long) {
		requirePlat(user)
		repo.findById(id) ?: throw BizException.badRequest("发版记录不存在")
		repo.delete(id)
	}

	private fun validateBody(request: UpsertAppReleaseRequest): Validated {
		val appId = try {
			AppReleaseIds.normalizeAppId(request.appId)
		} catch (e: IllegalArgumentException) {
			throw BizException.badRequest(e.message ?: "appId 无效")
		}
		val platform = try {
			AppReleaseIds.normalizePlatform(request.platform)
		} catch (e: IllegalArgumentException) {
			throw BizException.badRequest(e.message ?: "platform 无效")
		}
		val versionName = request.versionName.trim()
		if (versionName.isEmpty() || versionName.length > 32) {
			throw BizException.badRequest("请填写 versionName（≤32）")
		}
		if (request.versionCode <= 0) {
			throw BizException.badRequest("versionCode 须为正整数")
		}
		val apkUrl = request.apkUrl.trim()
		if (!apkUrl.startsWith("/uploads/") || apkUrl.contains("..")) {
			throw BizException.badRequest("apkUrl 须为 /uploads/... 相对路径")
		}
		if (!apkUrl.lowercase().endsWith(".apk")) {
			throw BizException.badRequest("请上传 .apk 文件")
		}
		val changelog = request.changelog?.trim()?.ifBlank { null }?.take(2000)
		return Validated(appId, platform, versionName, request.versionCode, apkUrl, changelog)
	}

	private data class Validated(
		val appId: String,
		val platform: String,
		val versionName: String,
		val versionCode: Int,
		val apkUrl: String,
		val changelog: String?,
	)

	private fun requirePlat(user: LoginUser) {
		if (user.reserved || user.hasPermission(PermissionCodes.PLAT_ACCESS)) return
		throw BizException.forbidden("需要系统平台权限")
	}

	private fun toVo(row: AppReleaseJdbcRepository.Row) = AppReleaseVo(
		id = row.id,
		appId = row.appId,
		platform = row.platform,
		versionName = row.versionName,
		versionCode = row.versionCode,
		forceUpdate = row.forceUpdate == 1,
		apkUrl = row.apkUrl,
		changelog = row.changelog,
		published = row.published == 1,
		publishedAt = row.publishedAt?.atZone(zone)?.format(dtFmt),
		createTime = row.createTime.atZone(zone).format(dtFmt),
		createName = row.createName,
		updateTime = row.updateTime?.atZone(zone)?.format(dtFmt),
	)
}
