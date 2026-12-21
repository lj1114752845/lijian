package com.ljq.nursing.common.api

/**
 * 规范化分页参数：page 从 1 起，pageSize 默认 20、上限 100。
 */
data class PageQuery(
	val page: Int,
	val pageSize: Int,
) {
	val offset: Int get() = (page - 1) * pageSize

	companion object {
		const val DEFAULT_PAGE = 1
		const val DEFAULT_PAGE_SIZE = 20
		const val MAX_PAGE_SIZE = 100

		fun of(page: Int?, pageSize: Int?): PageQuery {
			val p = (page ?: DEFAULT_PAGE).coerceAtLeast(1)
			val size = (pageSize ?: DEFAULT_PAGE_SIZE).coerceIn(1, MAX_PAGE_SIZE)
			return PageQuery(page = p, pageSize = size)
		}
	}
}
