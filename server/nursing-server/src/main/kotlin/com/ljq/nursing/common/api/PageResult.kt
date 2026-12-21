package com.ljq.nursing.common.api

/**
 * 统一分页结果，放在 [ApiResult.data]。
 * page 从 1 起，与前端 Naive UI 一致。
 */
data class PageResult<T>(
	val list: List<T>,
	val total: Long,
	val page: Int,
	val pageSize: Int,
) {
	companion object {
		fun <T> of(list: List<T>, total: Long, query: PageQuery): PageResult<T> {
			return PageResult(list = list, total = total, page = query.page, pageSize = query.pageSize)
		}

		fun <T> empty(query: PageQuery): PageResult<T> = of(emptyList(), 0L, query)
	}
}
