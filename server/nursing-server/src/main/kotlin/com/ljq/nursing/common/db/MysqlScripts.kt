package com.ljq.nursing.common.db

/** 拆 MySQL 过程脚本（无 DELIMITER）：过程外 `--` 丢掉，过程体内注释保留。 */
object MysqlScripts {
	/** mysqldump 会写 DEFINER=`user`@`host`；本仓库种子禁止，安装时一律剥掉。 */
	private val DEFINER_CLAUSE = Regex(
		"""(?i)\s*DEFINER\s*=\s*(?:`[^`]+`\s*@\s*`[^`]+`|'[^']+'\s*@\s*'[^']+'|"[^"]+"\s*@\s*"[^"]+"|\S+)""",
	)

	fun stripDefiner(sql: String): String = DEFINER_CLAUSE.replace(sql, " ")

	fun splitProcedures(raw: String): List<String> {
		val out = ArrayList<String>()
		val buf = StringBuilder()
		var inCreate = false
		for (line in raw.lines()) {
			val t = line.trim()
			if (!inCreate) {
				if (t.isEmpty() || t.startsWith("--")) continue
				if (t.startsWith("DROP ", ignoreCase = true)) {
					out += t.trimEnd(';')
					continue
				}
				if (t.startsWith("CREATE ", ignoreCase = true)) {
					inCreate = true
					buf.setLength(0)
					buf.append(stripDefiner(line)).append('\n')
					continue
				}
			} else {
				buf.append(line).append('\n')
				// 仅 END; 结束过程。裸 END 可能是 CASE…END，不能当过程结束。
				if (t.equals("END;", ignoreCase = true)) {
					out += buf.toString().trim().trimEnd(';')
					inCreate = false
				}
			}
		}
		return out.filter { it.isNotBlank() }
	}
}
