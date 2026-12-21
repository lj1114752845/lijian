package com.ljq.nursing.common.exception

import org.springframework.dao.DataAccessException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import java.sql.SQLException

/** 把 MySQL 唯一冲突转成业务冲突，避免冒成「服务异常」。 */
object UniqueConflicts {
	fun <T> runOrConflict(conflictMessage: String, block: () -> T): T {
		try {
			return block()
		} catch (ex: DuplicateKeyException) {
			throw BizException.conflict(conflictMessage)
		} catch (ex: DataIntegrityViolationException) {
			if (looksLikeUnique(ex)) throw BizException.conflict(conflictMessage)
			throw ex
		} catch (ex: DataAccessException) {
			if (looksLikeUnique(ex)) throw BizException.conflict(conflictMessage)
			throw ex
		} catch (ex: RuntimeException) {
			if (looksLikeUnique(ex)) throw BizException.conflict(conflictMessage)
			throw ex
		}
	}

	/**
	 * 仅认「唯一/重复键」信号。
	 * 不可把整类 [DataIntegrityViolationException] 当唯一冲突（外键/非空等也会是该类），
	 * 否则列表 SQL（含 JOIN 表名）进异常文案后会被 [resolveConflictMessage] 误标成「科室编码已存在」。
	 */
	fun looksLikeUnique(ex: Throwable): Boolean {
		var current: Throwable? = ex
		while (current != null) {
			if (current is DuplicateKeyException) return true
			if (current is SQLException && current.errorCode == 1062) return true
			val msg = current.message.orEmpty().lowercase()
			if (
				"duplicate entry" in msg ||
				"duplicate key" in msg ||
				"unique constraint" in msg ||
				("唯一" in msg && ("约束" in msg || "索引" in msg || "键" in msg))
			) {
				return true
			}
			current = current.cause
		}
		return false
	}

	/**
	 * 按**约束名**映射可读文案；禁止用「表名 + code」扫整段 SQL（JOIN 文案会误伤）。
	 */
	fun resolveConflictMessage(ex: Throwable): String {
		val raw = buildString {
			var current: Throwable? = ex
			while (current != null) {
				append(' ').append(current.message.orEmpty())
				current = current.cause
			}
		}.lowercase()

		return when {
			"uk_lmn_sys_dept_code" in raw || "uk_lmn_sys_dept_his_code" in raw ->
				"科室编码已存在"
			"uk_lmn_sys_user_emp_no" in raw -> "工号已存在"
			"uk_lmn_sys_role_code" in raw -> "角色编码已存在"
			"uk_lmn_sys_permission_code" in raw -> "权限编码已存在"
			"uk_lmn_sheet_item_option" in raw -> "选项编码已存在"
			"pk_lmn_sheet_item" in raw -> "文书项编码已存在"
			"pk_sheet" in raw || "uk_lmn_sheet" in raw -> "文书编码已存在"
			"duplicate" in raw || "unique" in raw || "唯一" in raw -> "编码已存在"
			else -> "数据已存在，请检查唯一字段"
		}
	}
}
