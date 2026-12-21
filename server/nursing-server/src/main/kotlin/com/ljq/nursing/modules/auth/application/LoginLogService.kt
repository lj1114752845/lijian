package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.modules.auth.api.dto.LoginLogRowVo
import com.ljq.nursing.modules.auth.infra.LoginLogJdbcRepository
import org.springframework.stereotype.Service
import java.time.Instant

@Service
class LoginLogService(
	private val loginLogs: LoginLogJdbcRepository,
) {
	fun page(
		empNo: String?,
		userName: String?,
		clientChannel: String?,
		deviceType: String?,
		from: Instant?,
		to: Instant?,
		pageQuery: PageQuery,
	): PageResult<LoginLogRowVo> {
		val total = loginLogs.count(empNo, userName, clientChannel, deviceType, from, to)
		if (total == 0L) return PageResult.empty(pageQuery)
		val list = loginLogs.page(
			empNo = empNo,
			userName = userName,
			clientChannel = clientChannel,
			deviceType = deviceType,
			from = from,
			to = to,
			offset = pageQuery.offset,
			limit = pageQuery.pageSize,
		)
		return PageResult.of(list, total, pageQuery)
	}
}
