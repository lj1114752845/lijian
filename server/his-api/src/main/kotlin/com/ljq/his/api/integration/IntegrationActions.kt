package com.ljq.his.api.integration

/**
 * 标准消息 category 常量集合。
 *
 * 固定类别的 action 在各 *Actions 对象中声明；床旁与输血类别（BLOOD、MED_ORAL、MED_INJECT、
 * INFUSION、SKIN、SPECIMEN、CARE_OP、CARE_OP_SCAN）为开放出站类别，医院自定义步骤走开放字符串，
 * 不为医院流程新增封闭枚举。[CUSTOM] 仅用于入站且 action 必须以 CUSTOM_ 开头。
 */
object IntegrationCategories {
	const val ORG = "ORG"
	const val PATIENT = "PATIENT"
	const val VISIT = "VISIT"
	const val DIAGNOSIS = "DIAGNOSIS"
	const val ALLERGY = "ALLERGY"
	const val ISOLATION = "ISOLATION"
	const val ORDER = "ORDER"
	const val EXECUTION = "EXECUTION"
	const val LAB = "LAB"
	const val SPECIMEN = "SPECIMEN"
	const val EXAM = "EXAM"
	const val CRITICAL = "CRITICAL"
	const val BLOOD = "BLOOD"
	const val SURGERY = "SURGERY"
	const val NURSING_TASK = "NURSING_TASK"
	const val NOTICE = "NOTICE"
	const val MED_ORAL = "MED_ORAL"
	const val MED_INJECT = "MED_INJECT"
	const val INFUSION = "INFUSION"
	const val SKIN = "SKIN"
	const val CARE_OP = "CARE_OP"
	const val CARE_OP_SCAN = "CARE_OP_SCAN"
	const val CUSTOM = "CUSTOM"
}

/** ORG 类别的固定入站动作：科室/病区单元、员工与字典快照。 */
object OrgActions {
	const val UNIT_REGISTERED = "ORG_UNIT_REGISTERED"
	const val UNIT_UPDATED = "ORG_UNIT_UPDATED"
	const val STAFF_REGISTERED = "STAFF_REGISTERED"
	const val STAFF_UPDATED = "STAFF_UPDATED"
	const val DICT_SNAPSHOT_SYNCED = "DICT_SNAPSHOT_SYNCED"
}

/** PATIENT 类别的固定入站动作：患者登记与信息更新。 */
object PatientActions {
	const val REGISTERED = "PATIENT_REGISTERED"
	const val UPDATED = "PATIENT_UPDATED"
}

/** VISIT 类别的固定入站动作：入院、信息变更、转科、床位、出院及等级/饮食/责任护士变更。 */
object VisitActions {
	const val ADMITTED = "VISIT_ADMITTED"
	const val INFO_UPDATED = "VISIT_INFO_UPDATED"
	const val TRANSFER_OUT_NOTIFIED = "VISIT_TRANSFER_OUT_NOTIFIED"
	const val TRANSFERRED = "VISIT_TRANSFERRED"
	const val TRANSFER_CANCELLED = "VISIT_TRANSFER_CANCELLED"
	const val BED_CHANGED = "VISIT_BED_CHANGED"
	const val DISCHARGED = "VISIT_DISCHARGED"
	const val NO_FEE_DISCHARGED = "VISIT_NO_FEE_DISCHARGED"
	const val DISCHARGE_CANCELLED = "VISIT_DISCHARGE_CANCELLED"
	const val ADMISSION_CANCELLED = "VISIT_ADMISSION_CANCELLED"
	const val DANGER_LEVEL_CHANGED = "VISIT_DANGER_LEVEL_CHANGED"
	const val NURSE_LEVEL_CHANGED = "VISIT_NURSE_LEVEL_CHANGED"
	const val DIET_CHANGED = "VISIT_DIET_CHANGED"
	const val DUTY_STAFF_CHANGED = "VISIT_DUTY_STAFF_CHANGED"
}

/** DIAGNOSIS 类别的固定入站动作：诊断记录与更新。 */
object DiagnosisActions {
	const val RECORDED = "DIAGNOSIS_RECORDED"
	const val UPDATED = "DIAGNOSIS_UPDATED"
}

/** ALLERGY 类别的固定入站动作：过敏记录、订正与整批快照替换。 */
object AllergyActions {
	const val RECORDED = "ALLERGY_RECORDED"
	const val CORRECTED = "ALLERGY_CORRECTED"
	const val SNAPSHOT_REPLACED = "ALLERGY_SNAPSHOT_REPLACED"
}

/** ISOLATION 类别的固定入站动作：隔离开始、更新与结束。 */
object IsolationActions {
	const val STARTED = "ISOLATION_STARTED"
	const val UPDATED = "ISOLATION_UPDATED"
	const val ENDED = "ISOLATION_ENDED"
}

/**
 * ORDER 类别的固定动作。
 *
 * 除 [REVIEW_SUBMITTED] 为唯一固定出站动作（审嘱提交）外，其余均为入站动作。
 */
object OrderActions {
	const val CREATED = "ORDER_CREATED"
	const val INFO_UPDATED = "ORDER_INFO_UPDATED"
	const val CLINICAL_UPDATED = "ORDER_CLINICAL_UPDATED"
	const val VERIFIED = "ORDER_VERIFIED"
	const val STOPPED = "ORDER_STOPPED"
	const val CANCELLED = "ORDER_CANCELLED"
	const val VOIDED = "ORDER_VOIDED"
	const val REVIEW_SUBMITTED = "ORDER_REVIEW_SUBMITTED"
}

/** EXECUTION 类别的固定入站动作：执行计划批量创建、更新、改期、取消与作废。 */
object ExecutionActions {
	const val PLAN_CREATED = "EXEC_PLAN_CREATED"
	const val PLAN_UPDATED = "EXEC_PLAN_UPDATED"
	const val PLAN_RESCHEDULED = "EXEC_PLAN_RESCHEDULED"
	const val PLAN_CANCELLED = "EXEC_PLAN_CANCELLED"
	const val PLAN_VOIDED = "EXEC_PLAN_VOIDED"
}

/**
 * LAB 类别的固定入站动作：检验申请、状态变更、报告发布与结果 upsert。
 *
 * RESULT_UPSERT 与 RESULT 使用同一 LabReportData 载荷，由护理侧按报告唯一号幂等。
 */
object LabActions {
	const val REQUESTED = "LAB_REQUESTED"
	const val REQUEST_UPDATED = "LAB_REQUEST_UPDATED"
	const val REQUEST_STATUS_CHANGED = "LAB_REQUEST_STATUS_CHANGED"
	const val REQUEST_CANCELLED = "LAB_REQUEST_CANCELLED"
	const val REPORT_RELEASED = "LAB_REPORT_RELEASED"
	const val REPORT_UPDATED = "LAB_REPORT_UPDATED"
	const val RESULT = "LAB_RESULT"
	const val RESULT_UPSERT = "LAB_RESULT_UPSERT"
}

/**
 * SPECIMEN 类别的动作常量。
 *
 * 前四个为固定入站动作；[EXEC]、[SEND] 是开放出站类别下的步骤示例，
 * 实际 action 由流程配置决定，不按此封闭枚举限制医院扩展。
 */
object SpecimenActions {
	const val REGISTERED = "SPECIMEN_REGISTERED"
	const val UPDATED = "SPECIMEN_UPDATED"
	const val BARCODE_UPDATED = "SPECIMEN_BARCODE_UPDATED"
	const val CANCELLED = "SPECIMEN_CANCELLED"
	const val EXEC = "EXEC"
	const val SEND = "SEND"
}

/** EXAM 类别的固定入站动作：检查申请、状态变更、报告发布与结果 upsert。 */
object ExamActions {
	const val REQUESTED = "EXAM_REQUESTED"
	const val REQUEST_UPDATED = "EXAM_REQUEST_UPDATED"
	const val REQUEST_STATUS_CHANGED = "EXAM_REQUEST_STATUS_CHANGED"
	const val REQUEST_CANCELLED = "EXAM_REQUEST_CANCELLED"
	const val REPORT_RELEASED = "EXAM_REPORT_RELEASED"
	const val REPORT_UPDATED = "EXAM_REPORT_UPDATED"
	const val RESULT = "EXAM_RESULT"
	const val RESULT_UPSERT = "EXAM_RESULT_UPSERT"
}

/** CRITICAL 类别的固定入站动作：危急值新增、更新与取消。 */
object CriticalActions {
	const val RAISED = "CRITICAL_RAISED"
	const val UPDATED = "CRITICAL_UPDATED"
	const val CANCELLED = "CRITICAL_CANCELLED"
}

/**
 * BLOOD 类别的动作常量。
 *
 * 前六个（ISSUED 至 TASK_CANCELLED）为固定入站动作：发血与输血任务。
 * 其余为开放出站类别下的血袋流程步骤示例（核收、输注、巡视、反应、记录、销毁等），
 * 医院可配置自定义 action，不按此封闭枚举限制。
 */
object BloodActions {
	const val ISSUED = "BLOOD_ISSUED"
	const val ISSUE_UPDATED = "BLOOD_ISSUE_UPDATED"
	const val ISSUE_CANCELLED = "BLOOD_ISSUE_CANCELLED"
	const val TASK_ASSIGNED = "BLOOD_TASK_ASSIGNED"
	const val TASK_UPDATED = "BLOOD_TASK_UPDATED"
	const val TASK_CANCELLED = "BLOOD_TASK_CANCELLED"
	const val RECEIVE = "RECEIVE"
	const val START = "START"
	const val TOUR = "TOUR"
	const val OBSERVE = "OBSERVE"
	const val END = "END"
	const val ABORT = "ABORT"
	const val POST_OBSERVE = "POST_OBSERVE"
	const val RECYCLE = "RECYCLE"
	const val RECORD = "RECORD"
	const val PRE_ASSESS = "PRE_ASSESS"
	const val VITAL = "VITAL"
	const val POST_ASSESS = "POST_ASSESS"
	const val REACTION = "REACTION"
	const val DESTROY = "DESTROY"
}

/** SURGERY 类别的固定入站动作：手术排程、改期、信息更新、开始、完成、取消与重开。 */
object SurgeryActions {
	const val SCHEDULED = "SURGERY_SCHEDULED"
	const val RESCHEDULED = "SURGERY_RESCHEDULED"
	const val INFO_UPDATED = "SURGERY_INFO_UPDATED"
	const val STARTED = "SURGERY_STARTED"
	const val COMPLETED = "SURGERY_COMPLETED"
	const val CANCELLED = "SURGERY_CANCELLED"
	const val REOPENED = "SURGERY_REOPENED"
}

/**
 * NURSING_TASK 类别的固定入站动作：HIS 直接下发护理任务及其更新、取消。
 *
 * 与 CUSTOM 的边界：本类别是 HIS 直接派任务；CUSTOM 只报事实，是否生效由护理规则决定。
 */
object NursingTaskActions {
	const val ASSIGNED = "NURSING_TASK_ASSIGNED"
	const val UPDATED = "NURSING_TASK_UPDATED"
	const val CANCELLED = "NURSING_TASK_CANCELLED"
}

/** NOTICE 类别的固定入站动作：通知发布与撤回。 */
object NoticeActions {
	const val PUBLISHED = "NOTICE_PUBLISHED"
	const val WITHDRAWN = "NOTICE_WITHDRAWN"
}

/**
 * CUSTOM 类别的示例自定义动作。
 *
 * CUSTOM 为仅入站的开放类别，实际 action 为 CUSTOM_ 前缀的开放字符串，
 * 由 adapter 映射与流程配置决定；此常量只是已知示例，不限制医院扩展。
 */
object CustomActions {
	const val REHAB_NOTICE = "CUSTOM_REHAB_NOTICE"
}

/** MED_ORAL 开放出站类别的默认步骤示例；实际 action 由床旁流程配置决定。 */
object MedOralActions {
	const val EXEC = "EXEC"
}

/** MED_INJECT 开放出站类别的默认步骤示例；实际 action 由床旁流程配置决定。 */
object MedInjectActions {
	const val EXEC = "EXEC"
}

/** INFUSION 开放出站类别的默认步骤示例；实际 action 由床旁流程配置决定。 */
object InfusionActions {
	const val START = "START"
	const val END = "END"
}

/** SKIN 开放出站类别的默认步骤示例；实际 action 由床旁流程配置决定。 */
object SkinActions {
	const val VERIFY = "VERIFY"
	const val RESULT = "RESULT"
}

/** CARE_OP 开放出站类别的默认步骤示例；实际 action 由护理操作配置决定。 */
object CareOpActions {
	const val EXEC = "EXEC"
}

/** CARE_OP_SCAN 开放出站类别的默认步骤示例；实际 action 由扫码操作配置决定。 */
object CareOpScanActions {
	const val EXEC = "EXEC"
}
