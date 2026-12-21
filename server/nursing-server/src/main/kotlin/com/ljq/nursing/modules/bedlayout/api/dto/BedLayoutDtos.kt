package com.ljq.nursing.modules.bedlayout.api.dto

import com.ljq.nursing.modules.bedlayout.domain.UiLayoutCodes
import com.ljq.nursing.modules.bedlayout.domain.UiLayoutTypes

data class BedCardLayoutVo(
	val id: String? = null,
	val layoutType: String,
	val code: String = UiLayoutCodes.DEFAULT,
	val scope: String,
	val wardCode: String? = null,
	val name: String? = null,
	val isDefault: Boolean = false,
	val layoutJson: String,
	val version: Int = 1,
)

data class SaveBedCardLayoutRequest(
	val scope: String = "GLOBAL",
	val wardCode: String? = null,
	val code: String? = null,
	val name: String? = null,
	val isDefault: Boolean? = null,
	val layoutJson: String = "",
	val layoutType: String = UiLayoutTypes.BED_CARD,
)

data class SetDefaultLayoutRequest(
	val layoutType: String,
	val scope: String = "GLOBAL",
	val wardCode: String? = null,
	val code: String,
)
