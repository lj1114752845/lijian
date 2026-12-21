package com.ljq.neusoftmock.domain;

/**
 * 预集成交互服务（护理 Day-2 范围）。
 * path / serviceCode / action 对齐《预集成-集成需求表-交互服务》清单。
 * interactionId = HL7 V3 根元素名（样例骨架）。
 */
public enum NeusoftAction {
	CREATE_MEDICAL_VISIT("II0012", "/EncounterInpatientPoint/MedicalVisit", "createMedicalVisit", "注册住院患者登记信息", "PRPA_IN400001UV", "XXXX_MedicalVisit"),
	UPDATE_MEDICAL_VISIT("IU0013", "/EncounterInpatientPoint/MedicalVisit", "updateMedicalVisit", "住院就诊信息更新服务", "PRPA_IN400002UV", "XXXX_MedicalVisit"),
	CREATE_ADMISSIONS("II0015", "/EncounterInpatientPoint/createAdmissions", "createAdmissions", "注册住院患者接诊信息", "PRPA_IN400003UV", "XXXX_Admissions"),
	CANCEL_ADMISSIONS("ID0015", "/EncounterInpatientPoint/createAdmissions", "cancleAdmissions", "取消住院患者接诊信息", "PRPA_IN400003UV", "XXXX_Admissions"),
	TRANSFER_DEPT_OUT("II0016", "/EncounterInpatientPoint/TransferDeptOut", "createTransferDeptOut", "注册患者转科转出信息", "PRPA_IN400004UV", "XXXX_TransferDeptOut"),
	CANCEL_TRANSFER_DEPT_OUT("ID0017", "/EncounterInpatientPoint/TransferDeptOut", "deleteTransferDeptOut", "取消患者转科信息", "PRPA_IN400005UV", "XXXX_TransferDeptOut"),
	TRANSFER_DEPT_IN("II0018", "/EncounterInpatientPoint/TransferDeptIn", "createTransferDeptIn", "注册患者转科转入信息", "PRPA_IN400006UV", "XXXX_TransferDeptIn"),
	TRANSFER_BED("II0020", "/EncounterInpatientPoint/TransferBed", "createTransferBed", "注册患者床位变更信息", "PRPA_IN400007UV", "XXXX_TransferBed"),
	TRANSFER_DOCTOR("II0021", "/EncounterInpatientPoint/TransferDoctor", "createTransferDoctor", "注册患者医护变更信息", "PRPA_IN400008UV", "XXXX_TransferDoctor"),
	DISCHARGE("II0022", "/EncounterInpatientPoint/DischargedInfo", "createDischargedInfo", "出院登记信息新增服务", "PRPA_IN400009UV", "XXXX_DischargedInfo"),
	CANCEL_DISCHARGE("ID0024", "/EncounterInpatientPoint/DischargedInfo", "deleteDischargedInfo", "取消出院登记", "PRPA_IN400010UV", "XXXX_DischargedInfo"),
	NO_FEE_DISCHARGE("II0025", "/EncounterInpatientPoint/NoFeeDischargedInfo", "createNoFeeDischargedInfo", "注册患者无费退院信息", "PRPA_IN400011UV", "XXXX_NoFeeDischarged"),
	INPATIENT_VISIT_EVENT("II0243", "/InpatientVisit/Event", "createInpatientVisitEvent", "注册住院患者就诊事件", "PRPA_IN400012UV", "XXXX_InpatientVisitEvent"),
	CREATE_ORDER("OI0074", "/Order/Order", "createOrder", "注册医嘱信息", "POOR_IN200901UV", "XXXX_Order"),
	UPDATE_ORDER("OU0075", "/Order/Order", "updateOrder", "医嘱信息更新服务", "POOR_IN200902UV", "XXXX_Order"),
	CANCEL_ORDER("OD0077", "/Order/Order", "cancleOrder", "作废医嘱信息", "POOR_IN200903UV", "XXXX_Order"),
	STOP_ORDER("OI0079", "/Order/Order", "stopOrder", "注册医嘱停止信息", "POOR_IN200904UV", "XXXX_Order"),
	CREATE_ORDER_EXECUTE_FORM("OI0083", "/Order/OrderExecuteForm", "createOrderExecuteForm", "注册医嘱执行单信息", "POOR_IN200905UV", "XXXX_OrderExecuteForm"),
	CANCEL_ORDER_EXECUTE_FORM("OD0084", "/Order/OrderExecuteForm", "cancleOrderExecuteForm", "作废医嘱执行单信息", "POOR_IN200906UV", "XXXX_OrderExecuteForm"),
	CREATE_ORDER_EXECUTE_EVENT("OU0085", "/Order/OrderExecuteEvent", "createOrderExecuteEvent", "医嘱执行状态信息更新服务", "POOR_IN200907UV", "XXXX_OrderExecuteEvent"),
	REG_ORDER_OPEN_REVIEW("OI0087", "/RegOrder/review", "regOrderOpenReview", "注册医嘱审核信息", "POOR_IN200908UV", "XXXX_RegOrderReview"),
	CREATE_LAB_REQUEST("LI0026", "/LabPoint/LabRequest", "createLabRequest", "注册检验申请单信息", "POOR_IN200901UV", "XXXX_LabRequest"),
	UPDATE_LAB_REQUEST("LU0027", "/LabPoint/LabRequest", "updateLabRequest", "检验申请信息更新服务", "POOR_IN200902UV", "XXXX_LabRequest"),
	CREATE_SPECIMEN("LI0037", "/LabPoint/Specimen", "createSpecimen", "注册标本信息", "POLB_IN224000UV01", "XXXX_Specimen"),
	CREATE_LAB_CRISIS("LI0040", "/LabPoint/LabCrisis", "createLabCrisis", "注册检验危急值信息", "POLB_IN224000UV01", "XXXX_LabCrisis"),
	CREATE_LAB_CRISIS_DEAL("LI0042", "/LabPoint/LabCrisisDealRes", "createLabCrisisDealRes", "注册检验危急值反馈结果信息", "POLB_IN224000UV01", "XXXX_LabCrisisDealRes"),
	CREATE_COMMON_LAB_REPORT("LI0044", "/LabReportPoint/CommonLabReport", "createCommonLabReport", "注册常规检验报告信息", "POLB_IN224000UV01", "XXXX_CommonLabReport"),
	CREATE_LAB_REPORT_EVENT("LI0046", "/LabReportPoint/LabReportEvent", "createLabReportEvent", "注册检验报告事件", "POLB_IN224000UV01", "XXXX_LabReportEvent"),
	CREATE_EXAM_REQUEST("CI0047", "/ExamPoint/ExamRequest", "createExamRequest", "注册检查申请单信息", "POOR_IN200901UV", "XXXX_ExamRequest"),
	/** 检查申请单状态变更（CU0056 / HIRP012）：预约/叫号/正在检查/检查完成/出报告等。 */
	UPDATE_EXAM_REQUEST("CU0056", "/ExamPoint/ExamRequest", "updateExamRequest", "检查申请单状态变更", "POOR_IN200902UV", "XXXX_ExamRequest"),
	CREATE_EXAM_REQUEST_EVENT("CI0057", "/ExamPoint/ExamRequestEvent", "createExamRequestEvent", "注册检查申请单事件", "POOR_IN200902UV", "XXXX_ExamRequestEvent"),
	/** 标本事件（LI0038 / HIRP011）：条码打印/采集/送检/接收/出结果等。 */
	CREATE_SPECIMEN_EVENT("LI0038", "/LabPoint/SpecimenEvent", "createSpecimenEvent", "注册标本事件", "POLB_IN224000UV01", "XXXX_SpecimenEvent"),
	/** 检验报告状态（HIRP003）：已审核/未审核/撤销审核。 */
	UPDATE_LAB_REPORT_STATUS("LU0045", "/LabReportPoint/LabReportStatus", "updateLabReportStatus", "检验报告状态变更", "POLB_IN224000UV01", "XXXX_LabReportStatus"),
	/** 危急值作废（LI0041）：取消对应开放通知任务。 */
	DELETE_LAB_CRISIS("LD0041", "/LabPoint/LabCrisis", "deleteLabCrisis", "作废检验危急值", "POLB_IN224000UV01", "XXXX_LabCrisis"),
	DELETE_EXAMINATION_CRISIS("CD0065", "/ExamPoint/ExaminationCrisis", "deleteExaminationCrisis", "作废检查危急值", "POLB_IN224000UV01", "XXXX_ExaminationCrisis"),
	CREATE_EXAMINATION_CRISIS("CI0062", "/ExamPoint/ExaminationCrisis", "createExaminationCrisis", "注册检查危急值信息", "POLB_IN224000UV01", "XXXX_ExaminationCrisis"),
	CREATE_EXAMINATION_CRISIS_DEAL("CI0063", "/ExamPoint/ExaminationCrisisDealRes", "createExaminationCrisisDealRes", "注册检查危急值反馈结果信息", "POLB_IN224000UV01", "XXXX_ExaminationCrisisDealRes"),
	CREATE_EXAMINATION_REPORT("CI0064", "/ExamPoint/ExaminationReport", "createExaminationReport", "注册检查报告信息", "POLB_IN224000UV01", "XXXX_ExaminationReport"),
	CREATE_EXAM_REPORT_EVENT("CI0066", "/ExamPoint/ExamReportEvent", "createExamReportEvent", "注册检查报告事件", "POLB_IN224000UV01", "XXXX_ExamReportEvent"),
	CREATE_ALLERGY("AI0001", "/EncounterInpatientPoint/medicalHistory", "createAllergy", "注册过敏信息", "PRPA_IN400020UV", "XXXX_Allergy"),
	UPDATE_ALLERGY("AU0002", "/EncounterInpatientPoint/medicalHistory", "updateAllergy", "更新过敏信息", "PRPA_IN400021UV", "XXXX_Allergy"),
	/** 联调隔离入站（→ 护理 PATIENT_ISOLATION_UPDATE）；非预集成表号，mock/adapter 约定。 */
	CREATE_ISOLATION("II0250", "/EncounterInpatientPoint/Isolation", "createIsolation", "注册患者隔离信息", "PRPA_IN400022UV", "XXXX_Isolation"),
	UPDATE_ISOLATION("IU0251", "/EncounterInpatientPoint/Isolation", "updateIsolation", "更新患者隔离信息", "PRPA_IN400023UV", "XXXX_Isolation"),
	CREATE_PATIENT_DIAGNOSIS("DI0001", "/EncounterInpatientPoint/Diagnosis", "createPatientDiagnosis", "注册患者诊断信息", "PRPA_IN400030UV", "XXXX_Diagnosis"),
	CREATE_OPERATION_PLAN("SI0001", "/SurgeryPoint/OperationPlan", "createOperationPlan", "注册手术安排信息", "PRSC_IN010201UV01", "XXXX_OperationPlan"),
	CANCEL_OPERATION_PLAN("SD0002", "/SurgeryPoint/OperationPlan", "cancleOperationPlan", "取消手术安排信息", "PRSC_IN010201UV01", "XXXX_OperationPlan"),
	CREATE_DEPARTMENT("MD0001", "/MasterData/Department", "createDepartment", "注册科室信息", "PRPM_IN301011UV01", "XXXX_Department"),
	CREATE_PRACTITIONER("MD0002", "/MasterData/Practitioner", "createPractitioner", "注册人员信息", "PRPM_IN301011UV01", "XXXX_Practitioner"),
	/** 联调发血入站（→ 护理 BLOOD_ISSUE）；非HIS 模拟器预集成表编号，仅 mock/adapter 约定。 */
	CREATE_BLOOD_ISSUE("BI0001", "/BloodPoint/BloodIssue", "createBloodIssue", "注册发血信息", "POOR_IN200901UV", "XXXX_BloodIssue"),
	/** 联调下发输血任务（→ 护理 BLOOD_TASK）；可带计划输血时间，非HIS 模拟器预集成表编号。 */
	CREATE_BLOOD_TASK("BI0002", "/BloodPoint/BloodTask", "createBloodTask", "下发输血任务", "POOR_IN200901UV", "XXXX_BloodTask"),
	/** 联调下发护理任务（→ 护理 HIS_TASK 通知类，无回写）；非HIS 模拟器预集成表编号，mock/adapter 约定。 */
	CREATE_NURSE_TASK("NI0001", "/NursingTask/Task", "createNurseTask", "下发护理任务", "POOR_IN200901UV", "XXXX_NursingTask"),
	/** 联调康复计划通知（→ 护理 CUSTOM_REHAB_NOTICE 长尾通道，仅规则监听）；非HIS 模拟器预集成表编号，mock/adapter 约定。 */
	CREATE_REHAB_NOTICE("NI0002", "/NursingTask/RehabNotice", "createRehabNotice", "康复计划通知", "POOR_IN200901UV", "XXXX_RehabNotice"),
	/** 护理输血执行事件回写 ACK（BLOOD_EVENT/HIRP014）；操作台不推。 */
	CREATE_BLOOD_EVENT("BI0005", "/BloodPoint/BloodEvent", "createBloodEvent", "输血执行事件回写", "POOR_IN200907UV", "XXXX_BloodEvent");

	private final String serviceCode;
	private final String path;
	private final String action;
	private final String label;
	private final String interactionId;
	private final String queue;

	NeusoftAction(
			String serviceCode,
			String path,
			String action,
			String label,
			String interactionId,
			String queue
	) {
		this.serviceCode = serviceCode;
		this.path = path;
		this.action = action;
		this.label = label;
		this.interactionId = interactionId;
		this.queue = queue;
	}

	public String serviceCode() {
		return serviceCode;
	}

	public String path() {
		return path;
	}

	public String action() {
		return action;
	}

	public String label() {
		return label;
	}

	public String interactionId() {
		return interactionId;
	}

	public String queue() {
		return queue;
	}

	public boolean isOutboundCallback() {
		return this == CREATE_ORDER_EXECUTE_EVENT
				|| this == REG_ORDER_OPEN_REVIEW
				|| this == CREATE_LAB_CRISIS_DEAL
				|| this == CREATE_EXAMINATION_CRISIS_DEAL
				|| this == CREATE_BLOOD_EVENT;
	}

	/**
	 * 操作台是否允许推护理：未接 Action 标红禁推，避免假绿。
	 */
	public boolean nursingInboundReady() {
		return !isOutboundCallback();
	}

	/** 操作台分组：组织主数据必须最先推。 */
	public String consoleGroup() {
		return switch (this) {
			case CREATE_DEPARTMENT, CREATE_PRACTITIONER -> "org";
			case CREATE_MEDICAL_VISIT, UPDATE_MEDICAL_VISIT, CREATE_ADMISSIONS, CANCEL_ADMISSIONS,
					TRANSFER_DEPT_OUT, CANCEL_TRANSFER_DEPT_OUT, TRANSFER_DEPT_IN,
					TRANSFER_BED, TRANSFER_DOCTOR, DISCHARGE, CANCEL_DISCHARGE,
					NO_FEE_DISCHARGE, INPATIENT_VISIT_EVENT -> "visit";
			case CREATE_ORDER, UPDATE_ORDER, CANCEL_ORDER, STOP_ORDER,
					CREATE_ORDER_EXECUTE_FORM, CANCEL_ORDER_EXECUTE_FORM -> "order";
			case CREATE_LAB_REQUEST, UPDATE_LAB_REQUEST, CREATE_SPECIMEN, CREATE_SPECIMEN_EVENT,
					CREATE_LAB_CRISIS, DELETE_LAB_CRISIS, CREATE_COMMON_LAB_REPORT, CREATE_LAB_REPORT_EVENT,
					UPDATE_LAB_REPORT_STATUS,
					CREATE_EXAM_REQUEST, UPDATE_EXAM_REQUEST, CREATE_EXAM_REQUEST_EVENT,
					CREATE_EXAMINATION_CRISIS, DELETE_EXAMINATION_CRISIS,
					CREATE_EXAMINATION_REPORT, CREATE_EXAM_REPORT_EVENT -> "result";
			case CREATE_ISOLATION, UPDATE_ISOLATION, CREATE_ALLERGY, UPDATE_ALLERGY,
					CREATE_PATIENT_DIAGNOSIS, CREATE_OPERATION_PLAN, CANCEL_OPERATION_PLAN,
					CREATE_BLOOD_ISSUE, CREATE_BLOOD_TASK -> "other";
			default -> "other";
		};
	}

	public String consoleGroupLabel() {
		return switch (consoleGroup()) {
			case "org" -> "0 · 组织主数据（最先）";
			case "visit" -> "1 · 入出转";
			case "order" -> "2 · 医嘱 / 执行 / 发药";
			case "result" -> "3 · 检验检查";
			default -> "4 · 其它";
		};
	}

	/**
	 * 操作台放置：toolbar=顶部新建；order-row/exec-row/visit-row=挂在对应账本行上。
	 */
	public String consolePlacement() {
		return switch (this) {
			case CREATE_ORDER -> "toolbar";
			case UPDATE_ORDER, CANCEL_ORDER, STOP_ORDER,
					CREATE_ORDER_EXECUTE_FORM -> "order-row";
			case CANCEL_ORDER_EXECUTE_FORM -> "exec-row";
			case CREATE_MEDICAL_VISIT -> "catalog";
			case CREATE_ADMISSIONS, CANCEL_ADMISSIONS, UPDATE_MEDICAL_VISIT, TRANSFER_BED, TRANSFER_DOCTOR,
					TRANSFER_DEPT_OUT, TRANSFER_DEPT_IN, CANCEL_TRANSFER_DEPT_OUT,
					DISCHARGE, CANCEL_DISCHARGE, NO_FEE_DISCHARGE, INPATIENT_VISIT_EVENT -> "visit-row";
			case CREATE_BLOOD_ISSUE -> "blood-row";
			case CREATE_BLOOD_TASK -> "blood-task";
			case CREATE_LAB_CRISIS, CREATE_EXAMINATION_CRISIS, DELETE_LAB_CRISIS, DELETE_EXAMINATION_CRISIS,
					CREATE_LAB_REQUEST, CREATE_EXAM_REQUEST, UPDATE_EXAM_REQUEST, CREATE_EXAM_REQUEST_EVENT,
					CREATE_COMMON_LAB_REPORT, CREATE_LAB_REPORT_EVENT, UPDATE_LAB_REPORT_STATUS,
					CREATE_EXAMINATION_REPORT, CREATE_EXAM_REPORT_EVENT,
					CREATE_ALLERGY, CREATE_ISOLATION, UPDATE_ISOLATION,
					CREATE_PATIENT_DIAGNOSIS, CREATE_SPECIMEN, CREATE_SPECIMEN_EVENT,
					CREATE_OPERATION_PLAN, CANCEL_OPERATION_PLAN -> "patient-toolbar";
			case CREATE_DEPARTMENT, CREATE_PRACTITIONER -> "toolbar";
			// 与 HIS 任务同款：专用表单卡推送（过敏/手术页签），不进通用动作台（toolbar 无病人上下文）
			case CREATE_NURSE_TASK, CREATE_REHAB_NOTICE -> "patient-toolbar";
			default -> "toolbar";
		};
	}

	public static NeusoftAction byAction(String action) {
		if (action == null) {
			return null;
		}
		for (NeusoftAction a : values()) {
			if (a.action.equalsIgnoreCase(action.trim())) {
				return a;
			}
		}
		return null;
	}
}
