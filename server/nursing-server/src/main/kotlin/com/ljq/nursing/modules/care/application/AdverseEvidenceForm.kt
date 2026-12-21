package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.exception.BizException

/**
 * 证据表单拼装与校验：勾选 → SheetConfig 快照；完成时校验 RecordData。
 * 护理措施与质控整改共用；不进文书台账；code 仅快照内标识。
 */
object AdverseEvidenceForm {
	const val SHEET_CODE = "QC_ADVERSE_EVIDENCE"
	const val SHEET_NAME = "整改完成证据"

	const val ITEM_NOTE = "NOTE"
	const val ITEM_PHOTOS = "PHOTOS"
	const val ITEM_VIDEOS = "VIDEOS"
	const val ITEM_FILES = "FILES"

	/** 上传落在 /uploads/yyyyMMdd/文件名，不再按类别分目录。 */
	private val UPLOAD_URL = Regex("^/uploads/\\d{8}/[^/\\\\]+$")

	private const val MEDIA_SEP = '|'

	data class Reqs(
		val note: Boolean = false,
		val photo: Boolean = false,
		val video: Boolean = false,
		val file: Boolean = false,
	) {
		fun any(): Boolean = note || photo || video || file
	}

	fun buildConfigJson(reqs: Reqs, mapper: ObjectMapper): String {
		val root = mapper.createObjectNode()
		root.put("code", SHEET_CODE)
		root.put("name", SHEET_NAME)
		root.put("enabled", 1)
		val items = mapper.createArrayNode()
		var order = 10
		if (reqs.note) {
			items.add(memoItem(mapper, ITEM_NOTE, "完成说明", order))
			order += 10
		}
		if (reqs.photo) {
			items.add(mediaItem(mapper, ITEM_PHOTOS, "照片", "Image", order, multi = true, maxCount = 6))
			order += 10
		}
		if (reqs.video) {
			items.add(mediaItem(mapper, ITEM_VIDEOS, "视频", "Video", order, multi = true, maxCount = 3))
			order += 10
		}
		if (reqs.file) {
			items.add(mediaItem(mapper, ITEM_FILES, "附件", "File", order, multi = true, maxCount = 6))
		}
		root.set<JsonNode>("items", items)
		return mapper.writeValueAsString(root)
	}

	/**
	 * 校验 evidenceData 相对 config；通过则返回规范化 JSON（仅保留 details 有值字段）。
	 * config 无 items 时允许空 data。
	 */
	/**
	 * @param resolveOriginalName 按上传 URL 取库表原名；缺展示名或展示名等于 URL 末段时使用
	 */
	fun validateAndNormalizeData(
		configJson: String?,
		dataNode: JsonNode?,
		mapper: ObjectMapper,
		resolveOriginalName: ((String) -> String?)? = null,
	): String? {
		val config = parseObject(configJson, mapper)
		val items = config?.get("items")?.takeIf { it.isArray } ?: mapper.createArrayNode()
		if (items.isEmpty) {
			return null
		}
		val detailsIn = dataNode?.get("details")?.takeIf { it.isObject }
			?: throw BizException.badRequest("请填写完成证据")
		val outDetails = mapper.createObjectNode()
		for (item in items) {
			if (!item.isObject) continue
			val code = item.path("code").asText("").trim()
			if (code.isEmpty()) continue
			val caption = item.path("caption").asText(code)
			val controlType = item.path("controlType").asText("")
			val required = item.path("extProperties").path("Required").asInt(0) == 1
			val cell = detailsIn.get(code)
			val value = cell?.path("value")?.takeIf { !it.isNull }?.asText()?.trim().orEmpty()
			val text = cell?.path("text")?.takeIf { !it.isNull }?.asText()?.trim().orEmpty()
			when (controlType) {
				"Image", "Video", "File" -> {
					val urls = splitMedia(value)
					if (required && urls.isEmpty()) {
						throw BizException.badRequest("请上传$caption")
					}
					val max = item.path("extProperties").path("MaxCount").asInt(0).takeIf { it > 0 } ?: 9
					if (urls.size > max) {
						throw BizException.badRequest("${caption}最多上传 $max 个")
					}
					for (url in urls) {
						if (!UPLOAD_URL.matches(url) || url.length > 300) {
							throw BizException.badRequest("${caption}地址不正确")
						}
					}
					if (urls.isNotEmpty()) {
						val names = splitMedia(text)
						val nameJoined = urls.mapIndexed { i, url ->
							resolveMediaDisplayName(url, names.getOrNull(i), resolveOriginalName)
						}.joinToString(MEDIA_SEP.toString())
						outDetails.set<JsonNode>(
							code,
							fieldNode(mapper, urls.joinToString(MEDIA_SEP.toString()), nameJoined),
						)
					}
				}
				else -> {
					if (required && value.isEmpty() && text.isEmpty()) {
						throw BizException.badRequest("请填写$caption")
					}
					if (value.isNotEmpty() || text.isNotEmpty()) {
						val v = value.ifEmpty { text }
						val t = text.ifEmpty { value }
						if (v.length > 1000) throw BizException.badRequest("${caption}过长")
						outDetails.set<JsonNode>(code, fieldNode(mapper, v, t))
					}
				}
			}
		}
		val record = mapper.createObjectNode()
		record.put("sheetCode", SHEET_CODE)
		record.put("status", 2)
		val root = mapper.createObjectNode()
		root.set<JsonNode>("record", record)
		root.set<JsonNode>("details", outDetails)
		return mapper.writeValueAsString(root)
	}

	fun reqLabels(configJson: String?, mapper: ObjectMapper): List<String> {
		val items = parseObject(configJson, mapper)?.get("items")?.takeIf { it.isArray } ?: return emptyList()
		return items.mapNotNull { n ->
			if (!n.isObject) return@mapNotNull null
			n.path("caption").asText("").trim().ifBlank { null }
		}
	}

	/** 任务 payload / 前端：是否含媒体控件（移动可据此要求 PC）。 */
	fun hasMediaItems(configJson: String?, mapper: ObjectMapper): Boolean {
		val items = parseObject(configJson, mapper)?.get("items")?.takeIf { it.isArray } ?: return false
		return items.any { n ->
			val t = n.path("controlType").asText("")
			t == "Image" || t == "Video" || t == "File"
		}
	}

	private fun memoItem(mapper: ObjectMapper, code: String, caption: String, sort: Int): ObjectNode {
		val n = mapper.createObjectNode()
		n.put("code", code)
		n.put("caption", caption)
		n.put("controlType", "Memo")
		n.put("sortOrder", sort)
		val ext = mapper.createObjectNode()
		ext.put("Required", 1)
		n.set<JsonNode>("extProperties", ext)
		return n
	}

	private fun mediaItem(
		mapper: ObjectMapper,
		code: String,
		caption: String,
		controlType: String,
		sort: Int,
		multi: Boolean,
		maxCount: Int,
	): ObjectNode {
		val n = mapper.createObjectNode()
		n.put("code", code)
		n.put("caption", caption)
		n.put("controlType", controlType)
		n.put("sortOrder", sort)
		val ext = mapper.createObjectNode()
		ext.put("Required", 1)
		if (multi) ext.put("Multi", 1)
		ext.put("MaxCount", maxCount)
		n.set<JsonNode>("extProperties", ext)
		return n
	}

	private fun fieldNode(mapper: ObjectMapper, value: String, text: String): ObjectNode {
		val n = mapper.createObjectNode()
		n.put("value", value)
		n.put("text", text)
		return n
	}

	private fun splitMedia(raw: String): List<String> =
		raw.split(MEDIA_SEP).map { it.trim() }.filter { it.isNotEmpty() }

	private fun fileNameFromUrl(url: String): String {
		val slash = url.replace('\\', '/').substringAfterLast('/')
		return slash.substringBefore('?').ifBlank { "附件" }
	}

	/** 优先保留非 URL 末段的展示名；否则查上传库原名；再否则 URL 末段。 */
	internal fun resolveMediaDisplayName(
		url: String,
		textName: String?,
		resolveOriginalName: ((String) -> String?)?,
	): String {
		val bare = fileNameFromUrl(url)
		val fromText = textName?.trim()?.takeIf { it.isNotEmpty() }
		if (fromText != null && !fromText.equals(bare, ignoreCase = true)) return fromText
		val fromStore = resolveOriginalName?.invoke(url)?.trim()?.takeIf { it.isNotEmpty() }
		if (fromStore != null) return fromStore
		return fromText ?: bare
	}

	private fun parseObject(raw: String?, mapper: ObjectMapper): ObjectNode? {
		val t = raw?.trim()?.ifBlank { null } ?: return null
		return try {
			val n = mapper.readTree(t)
			if (n is ObjectNode) n else null
		} catch (_: Exception) {
			null
		}
	}
}
