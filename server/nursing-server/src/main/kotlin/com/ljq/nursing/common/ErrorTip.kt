package com.ljq.nursing.common

/** 短错误摘要：异常类名 + message，截断；不落全量堆栈。 */
fun Throwable.errorTip(maxLen: Int = 500): String {
	val detail = message?.trim().orEmpty()
	val raw = if (detail.isEmpty()) javaClass.simpleName else "${javaClass.simpleName}: $detail"
	return raw.take(maxLen.coerceAtLeast(32))
}
