package com.ljq.nursing.modules.labexam.api.dto

import com.ljq.nursing.modules.critical.api.dto.CriticalValueVo
import java.time.Instant

data class LabItemVo(
	val itemCode: String? = null,
	val itemName: String? = null,
	val resultValue: String? = null,
	val resultUnit: String? = null,
	val refRange: String? = null,
	val abnormalFlag: String? = null,
)

data class LabReportVo(
	val reportId: String,
	val cureNo: String,
	val applyNo: String? = null,
	val reportTime: Instant? = null,
	val labDoctorName: String? = null,
	val sourceUrl: String? = null,
	val items: List<LabItemVo> = emptyList(),
)

data class ExamReportVo(
	val reportId: String,
	val cureNo: String,
	val applyNo: String? = null,
	val examCode: String? = null,
	val examName: String? = null,
	val findings: String? = null,
	val conclusion: String? = null,
	val reportTime: Instant? = null,
	val reportDoctorName: String? = null,
	val reportImageUrl: String? = null,
	val imageNo: String? = null,
)

/** 病人危急值记录见 [com.ljq.nursing.modules.critical.api.dto.CriticalValueVo]。 */
data class LabExamBundleVo(
	val labs: List<LabReportVo>,
	val exams: List<ExamReportVo>,
	val criticalValues: List<CriticalValueVo> = emptyList(),
)
