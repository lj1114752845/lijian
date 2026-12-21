package com.ljq.nursing.modules.sheetruntime.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetHttpProxyRequest
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetHttpProxyResponse
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetSqlRequest
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetSqlResponse
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.ColumnMapRowMapper
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import java.net.URI
import java.util.Locale

@Service
class SheetRuntimeService(
	private val jdbc: JdbcTemplate,
	@param:Value("\${server.port:8080}") private val serverPort: Int,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val rest = RestClient.create()

	fun execSql(request: SheetSqlRequest): SheetSqlResponse {
		val raw = request.sql.trim()
		if (raw.isEmpty()) {
			return SheetSqlResponse(rows = emptyList(), error = "sql 为空")
		}
		// 校验与执行同一份规范化文本，避免版本注释 /*!…*/ 藏匿写操作绕过校验
		val normalized = normalizeSql(raw)
		val forbidden = validateReadOnlySql(normalized)
		if (forbidden != null) {
			return SheetSqlResponse(rows = emptyList(), error = forbidden)
		}
		val bound = bindPlaceholders(normalized, request.params, request.fields, request.crossSheetData)
		val limited = ensureRowLimit(bound.sql)
		return try {
			val rows = if (bound.args.isEmpty()) {
				jdbc.query(limited, ColumnMapRowMapper())
			} else {
				jdbc.query(limited, ColumnMapRowMapper(), *bound.args.toTypedArray())
			}
			SheetSqlResponse(rows = rows.map { normalizeRow(it) })
		} catch (ex: Exception) {
			log.warn("sheet-runtime sql failed: {}", ex.message)
			SheetSqlResponse(rows = emptyList(), error = ex.message ?: "SQL 执行失败")
		}
	}

	fun proxyHttp(request: SheetHttpProxyRequest): SheetHttpProxyResponse {
		val method = request.method.trim().uppercase(Locale.ROOT)
		if (method != "GET" && method != "POST") {
			throw BizException.badRequest("仅支持 GET/POST")
		}
		val target = resolveAllowedUrl(request.url)
			?: throw BizException.badRequest("url 不在白名单（仅允许本服务相对路径 /api/...）")
		val auth = currentAuthorization()
		return try {
			val response = when (method) {
				"GET" -> {
					var spec = rest.get().uri(target)
					if (auth != null) spec = spec.header("Authorization", auth)
					spec.retrieve().toEntity(Any::class.java)
				}
				else -> {
					var spec = rest.post().uri(target)
					if (auth != null) spec = spec.header("Authorization", auth)
					if (request.body != null) {
						spec.body(request.body).retrieve().toEntity(Any::class.java)
					} else {
						spec.retrieve().toEntity(Any::class.java)
					}
				}
			}
			SheetHttpProxyResponse(status = response.statusCode.value(), data = response.body)
		} catch (ex: Exception) {
			log.warn("sheet-runtime http proxy failed: {}", ex.message)
			SheetHttpProxyResponse(status = 502, error = ex.message ?: "代理请求失败")
		}
	}

	private fun currentAuthorization(): String? {
		val attrs = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes ?: return null
		val req: HttpServletRequest = attrs.request
		return req.getHeader("Authorization")
	}

	/** 剥块注释/行注释（含 MySQL 版本注释），校验与执行共用。 */
	internal fun normalizeSql(sql: String): String =
		sql.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
			.replace(Regex("""--.*?$""", RegexOption.MULTILINE), " ")
			.replace(Regex("""\s+"""), " ")
			.trim()

	private fun validateReadOnlySql(sql: String): String? {
		val upper = sql.uppercase(Locale.ROOT)
		if (!(upper.startsWith("SELECT") || upper.startsWith("WITH"))) {
			return "仅允许 SELECT / WITH 查询"
		}
		if (sql.contains(';')) {
			return "禁止多语句"
		}
		val banned = Regex(
			"""\b(INSERT|UPDATE|DELETE|DROP|ALTER|CREATE|TRUNCATE|MERGE|EXEC|EXECUTE|GRANT|REVOKE|CALL|INTO|OUTFILE|DUMPFILE|LOAD_FILE|LOAD\s+DATA)\b""",
			RegexOption.IGNORE_CASE,
		)
		if (banned.containsMatchIn(sql)) {
			return "禁止写操作或存储过程调用"
		}
		if (hasCommaJoin(sql)) {
			return "禁止逗号 JOIN，请使用显式 JOIN"
		}
		return validateAllowedTables(sql)
	}

	/**
	 * `FROM a, b` 式隐式多表：第二表易漏出白名单。强制显式 JOIN。
	 * 括号内子查询的逗号不计入。
	 */
	internal fun hasCommaJoin(sql: String): Boolean {
		val fromMatch = Regex("""(?i)\bFROM\b""").find(sql) ?: return false
		val afterFrom = sql.substring(fromMatch.range.last + 1)
		val clauseEnd = Regex("""(?i)\b(?:WHERE|GROUP|ORDER|HAVING|LIMIT|UNION)\b""").find(afterFrom)
		val fromClause = if (clauseEnd != null) afterFrom.substring(0, clauseEnd.range.first) else afterFrom
		return stripParentheses(fromClause).contains(',')
	}

	private fun stripParentheses(s: String): String {
		val sb = StringBuilder()
		var depth = 0
		for (c in s) {
			when (c) {
				'(' -> depth++
				')' -> if (depth > 0) depth--
				else -> if (depth == 0) sb.append(c)
			}
		}
		return sb.toString()
	}

	/** SQL 层 LIMIT，避免大结果占满内存后再截断。 */
	internal fun ensureRowLimit(sql: String): String {
		if (Regex("""(?i)\bLIMIT\b""").containsMatchIn(sql)) return sql
		return "$sql LIMIT $MAX_RESULT_ROWS"
	}

	/**
	 * 仅允许临床文书只读表；禁止 `lmn_sys_*`、账号口令与任意库外表。
	 * 无 FROM/JOIN 的常量查询（如 `SELECT 1`）放行。
	 */
	private fun validateAllowedTables(sql: String): String? {
		val refs = TABLE_REF.findAll(sql).map { it.groupValues[1] }.toList()
		if (refs.isEmpty()) return null
		for (raw in refs) {
			val name = raw.trim().trim('`', '"').lowercase(Locale.ROOT)
			if (name.contains('.')) {
				return "禁止跨 schema 表引用：$raw"
			}
			if (DENIED_TABLE_PREFIXES.any { name.startsWith(it) }) {
				return "禁止访问系统表：$raw"
			}
			if (ALLOWED_TABLE_PREFIXES.none { name == it || name.startsWith(it) }) {
				return "表不在 SerSQL 白名单：$raw"
			}
		}
		return null
	}

	companion object {
		/** SerSQL 单次结果行数硬上限，防止大结果拖垮连接。 */
		const val MAX_RESULT_ROWS = 1000

		/** FROM/JOIN 后的表名（含反引号）；逗号 JOIN 已单独禁止。 */
		private val TABLE_REF = Regex(
			"""(?i)\b(?:FROM|JOIN)\s+`?([A-Za-z_][\w]*)`?""",
		)
		private val DENIED_TABLE_PREFIXES = listOf(
			"lmn_sys_",
			"information_schema",
			"performance_schema",
			"mysql",
			"sys",
		)
		/** 前缀或全名匹配即允许（小写比较）。 */
		private val ALLOWED_TABLE_PREFIXES = listOf(
			"lmn_visit",
			"lmn_patient",
			"lmn_sheet",
			"lmn_care",
			"lmn_hand",
			"lmn_nurse",
			"lmn_vital",
			"lmn_med",
			"lmn_ui_",
			"lmn_label",
			"his_",
		)
	}

	internal data class BoundSql(
		val sql: String,
		val args: List<Any?>,
	)

	/**
	 * 将 `$Param.x` / `@Item.x` / `@Sheet.x` / `@x` 换成 `?`，
	 * 参数按在 SQL 中的出现顺序收集（与 `?` 一一对应）。
	 */
	internal fun bindPlaceholders(
		sql: String,
		params: Map<String, Any?>,
		fields: Map<String, Any?>,
		crossSheetData: Map<String, Any?>,
	): BoundSql {
		data class Hit(val start: Int, val end: Int, val value: Any?)
		val hits = ArrayList<Hit>()
		val dollarParam = Regex("""\$""" + """Param\.([A-Za-z_][\w]*)""", RegexOption.IGNORE_CASE)
		for (m in dollarParam.findAll(sql)) {
			hits.add(Hit(m.range.first, m.range.last + 1, jdbcBindValue(lookupIgnoreCase(params, m.groupValues[1]))))
		}
		val atItem = Regex("""@(?:Item|Field)\.([A-Za-z_][\w]*)""", RegexOption.IGNORE_CASE)
		for (m in atItem.findAll(sql)) {
			hits.add(
				Hit(
					m.range.first,
					m.range.last + 1,
					jdbcBindValue(fieldValue(lookupIgnoreCase(fields, m.groupValues[1]))),
				),
			)
		}
		val atSheet = Regex("""@Sheet\.([A-Za-z_][\w]*)""", RegexOption.IGNORE_CASE)
		for (m in atSheet.findAll(sql)) {
			hits.add(Hit(m.range.first, m.range.last + 1, jdbcBindValue(lookupIgnoreCase(crossSheetData, m.groupValues[1]))))
		}
		val atBare = Regex("""@([A-Za-z_][\w]*)""")
		for (m in atBare.findAll(sql)) {
			val key = m.groupValues[1]
			if (key.equals("Item", true) || key.equals("Field", true) || key.equals("Sheet", true)) continue
			hits.add(Hit(m.range.first, m.range.last + 1, jdbcBindValue(lookupIgnoreCase(params, key))))
		}
		val ordered = hits.sortedBy { it.start }
		val args = ordered.map { it.value }
		var out = sql
		for (h in ordered.asReversed()) {
			out = out.replaceRange(h.start, h.end, "?")
		}
		return BoundSql(out, args)
	}

	private fun fieldValue(raw: Any?): Any? {
		if (raw is Map<*, *>) {
			val v = raw["value"] ?: raw["Value"]
			if (v != null) return v
			return raw["text"] ?: raw["Text"]
		}
		return raw
	}

	private fun lookupIgnoreCase(map: Map<String, Any?>, key: String): Any? {
		map[key]?.let { return it }
		return map.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
	}

	/** JDBC 绑定：标量原样；其它转字符串（与原先字面量语义一致）。 */
	private fun jdbcBindValue(value: Any?): Any? {
		if (value == null) return null
		return when (value) {
			is Number, is Boolean, is String -> value
			else -> value.toString()
		}
	}

	private fun normalizeRow(row: Map<String, Any?>): Map<String, Any?> {
		val out = linkedMapOf<String, Any?>()
		for ((k, v) in row) {
			out[k] = when (v) {
				is java.sql.Clob -> v.characterStream.readText()
				is ByteArray -> String(v)
				else -> v
			}
		}
		return out
	}

	private fun resolveAllowedUrl(url: String): URI? {
		val trimmed = url.trim()
		if (trimmed.isEmpty()) return null
		if (trimmed.startsWith("/api/")) {
			return URI.create("http://127.0.0.1:$serverPort$trimmed")
		}
		if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
			val uri = runCatching { URI.create(trimmed) }.getOrNull() ?: return null
			val host = uri.host?.lowercase(Locale.ROOT) ?: return null
			if ((host == "localhost" || host == "127.0.0.1") && uri.path?.startsWith("/api/") == true) {
				return uri
			}
			return null
		}
		return null
	}
}
