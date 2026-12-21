package com.ljq.nursing.modules.label.application

import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.label.infra.LabelPrintJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

@Service
class LabelPrintService(
	private val beds: BedJdbcRepository,
	private val labels: LabelPrintJdbcRepository,
) {
	/**
	 * 腕带等标签打印用病人列表（开放行 = 存储过程列别名）。
	 * 病区不在数据范围 → 空列表；须带 wardCode，避免误查全院。
	 */
	fun listPrintPatients(user: LoginUser, wardCode: String?): List<Map<String, String>> {
		val key = wardCode?.trim().orEmpty()
		if (key.isEmpty()) return emptyList()

		val wards = allowedWards(user)
		if (wards.isEmpty() && !user.dataScope.all) return emptyList()

		val focus = wards.find {
			it.code.equals(key, ignoreCase = true) || it.hisCode.equals(key, ignoreCase = true)
		} ?: return emptyList()

		val wardKeys = listOfNotNull(focus.code, focus.hisCode?.takeIf { it.isNotBlank() }).distinct()
		return labels.findPrintPatients(wardKeys)
			.filter { (it["cureNo"] ?: "").isNotBlank() }
	}

	private fun allowedWards(user: LoginUser): List<BedJdbcRepository.WardRow> {
		val all = beds.findEnabledWards()
		if (user.dataScope.all) return all
		val wardCodes = user.dataScope.wards.map { it.uppercase() }.toSet()
		val deptCodes = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wardCodes.isEmpty() && deptCodes.isEmpty()) return emptyList()
		return all.filter { ward ->
			ward.code.uppercase() in wardCodes ||
				(ward.parentCode != null && ward.parentCode.uppercase() in deptCodes)
		}
	}
}
