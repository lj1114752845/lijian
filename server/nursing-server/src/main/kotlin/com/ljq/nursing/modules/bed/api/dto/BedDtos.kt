package com.ljq.nursing.modules.bed.api.dto

/** 床位卡底部病区页签。id 对齐 lmn_sys_dept.code，与 dataScope.wards 一致；code 优先 his_code（业务请求用）。 */
data class BedWardVo(
	val id: String,
	val code: String,
	val name: String,
	/** 上级科室 id，供前端按科室分组筛选；不可当作业务选中值 */
	val parentId: Long? = null,
	val parentName: String? = null,
)

/** 管辖医护（工号 + 姓名快照；与 lmn_sys_user / 账号仅业务关联） */
data class BedStaffVo(
	val empNo: String,
	val name: String,
)

/** 与前端 BedPatient 对齐的床位卡行。 */
data class BedPatientVo(
	val id: String,
	/** HIS 患者主索引，对齐 lmn_patient.patient_id / lmn_sheet_record.patient_id */
	val patientId: String,
	val bedNo: String,
	val name: String,
	val age: String,
	val gender: String,
	/** 诊疗号，对齐 lmn_visit.cure_no */
	val cureNo: String,
	val diagnosis: String,
	val admitDate: String,
	val doctors: List<BedStaffVo>,
	val nurses: List<BedStaffVo>,
	val wardId: String,
	val stayStatus: String,
	val archiveStatus: String,
	/** 护理等级展示名（元数据 name，如 特/Ⅰ/Ⅱ/Ⅲ） */
	val careLevel: String,
	/** 护理等级代码（lmn_sys_metadata NURSE_LEVEL.code） */
	val careLevelCode: String,
	/** 费别/医保 */
	val insuranceType: String = "",
	/** 历史皮试摘要（明细表已下线，可空） */
	val skinTest: String = "",
	/** 风险小标拼接，如 危,重,坠 */
	val riskTags: String = "",
	val deptCode: String = "",
	val deptName: String = "",
	val admitSource: String = "",
	val dangerLevel: String = "",
)
