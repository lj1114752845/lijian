package com.ljq.nursing.modules.bedlayout.domain

/** `lmn_ui_layout.layout_type`：一类布局一种 JSON 契约。 */
object UiLayoutTypes {
	/** 床位卡画布（BedCardLayout JSON） */
	const val BED_CARD = "BED_CARD"
	/** 体温单画布（LayoutStructureNode JSON，@lijian/temp-chart） */
	const val TEMP_CHART = "TEMP_CHART"
	/** 腕带标签画布（LabelLayout JSON，坐标单位 mm） */
	const val LABEL_WRIST = "LABEL_WRIST"
	/** 床位卡标签画布（LabelLayout JSON，坐标单位 mm；默认方正） */
	const val LABEL_BED_CARD = "LABEL_BED_CARD"
	/** 护理大屏整份白板（DashApp JSON） */
	const val DASH_APP = "DASH_APP"
	/** 文书页眉 · 竖版（评估等） */
	const val PRINT_HEADER_PORTRAIT = "PRINT_HEADER_PORTRAIT"
	/** 文书页眉 · 横版（护理记录等） */
	const val PRINT_HEADER_LANDSCAPE = "PRINT_HEADER_LANDSCAPE"
	/** 质控端首页看板（QcHomeLayout JSON：grid widgets） */
	const val QC_HOME = "QC_HOME"

	val ALL: Set<String> = setOf(
		BED_CARD,
		TEMP_CHART,
		LABEL_WRIST,
		LABEL_BED_CARD,
		DASH_APP,
		PRINT_HEADER_PORTRAIT,
		PRINT_HEADER_LANDSCAPE,
		QC_HOME,
	)
}

/** `lmn_ui_layout.code` 约定：单套类布局用 DEFAULT。 */
object UiLayoutCodes {
	const val DEFAULT = "DEFAULT"
}
