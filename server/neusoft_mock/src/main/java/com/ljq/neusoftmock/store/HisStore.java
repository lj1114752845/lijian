package com.ljq.neusoftmock.store;

import com.ljq.neusoftmock.domain.DemoCatalog;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** HIS 模拟账本（SQLite）。发出去的业务和护理回写都落这里。 */
@Repository
public class HisStore {
	private final JdbcTemplate jdbc;

	public HisStore(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
		ensureDir();
		ensureSchema();
		seedOrgIfEmpty();
	}

	private static void ensureDir() {
		File dir = new File("data");
		if (!dir.exists()) {
			dir.mkdirs();
		}
	}

	/** SQLite 不支持 ADD COLUMN IF NOT EXISTS，先查 PRAGMA 再补列。 */
	private void ensureColumn(String table, String column, String type) {
		boolean exists = jdbc.query("PRAGMA table_info(" + table + ")",
				(rs, rowNum) -> rs.getString("name"))
			.stream()
			.anyMatch(column::equalsIgnoreCase);
		if (!exists) {
			jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
		}
	}

	private void ensureSchema() {
		jdbc.execute("PRAGMA foreign_keys = ON");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_dept (
					code TEXT PRIMARY KEY, name TEXT, hospital_code TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_ward (
					code TEXT PRIMARY KEY, name TEXT, dept_code TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_employee (
					empl_code TEXT PRIMARY KEY, empl_name TEXT, dept_code TEXT, ward_code TEXT, staff_type TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_patient (
					patient_id TEXT PRIMARY KEY, name TEXT, gender TEXT, age_text TEXT, birth_date TEXT,
					medical_record_no TEXT, phone TEXT, allergy_text TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_visit (
					inpatient_no TEXT PRIMARY KEY, patient_id TEXT, visit_id TEXT, visit_sq_no TEXT,
					ward_code TEXT, ward_name TEXT, dept_code TEXT, dept_name TEXT, bed_no TEXT, room_no TEXT,
					status TEXT, diagnosis TEXT, diagnosis_code TEXT, nurse_level TEXT, admit_time TEXT,
					insurance_type TEXT, danger_level TEXT, nursing_sync TEXT
				)""");
		ensureColumn("his_visit", "danger_level", "TEXT");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_order (
					order_id TEXT PRIMARY KEY, inpatient_no TEXT, visit_id TEXT, item_code TEXT, item_name TEXT,
					order_class TEXT, order_status TEXT, review_status TEXT, review_time TEXT, reviewer TEXT,
					review_remark TEXT, exec_status TEXT, nursing_sync TEXT,
					combo_no TEXT, combo_seq INTEGER, recipe_no TEXT, recipe_seq TEXT,
					long_temp_flag TEXT, order_time TEXT, freq_code TEXT, route_code TEXT, route_name TEXT,
					priority_code TEXT, skin_test_required INTEGER, is_solvent INTEGER,
					dose TEXT, dose_unit TEXT, freq_name TEXT, start_time TEXT
				)""");
		// 物品条码（器具类护理治疗等）：有码→adapter 分 CARE_OP_SCAN，无码→CARE_OP
		ensureColumn("his_order", "barcode", "TEXT");

		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_exec_plan (
					exec_plan_id TEXT PRIMARY KEY, order_id TEXT, inpatient_no TEXT, barcode TEXT,
					item_name TEXT, exec_status TEXT, planned_exec_time TEXT, exec_time TEXT, exec_nurse TEXT,
					skin_result TEXT, exec_times INTEGER
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_blood_apply (
					apply_no TEXT PRIMARY KEY, inpatient_no TEXT, order_id TEXT,
					product_id TEXT, product_code TEXT, product_name TEXT,
					blood_type TEXT, rh TEXT, volume_text TEXT,
					status TEXT, bag_no TEXT, created_at TEXT, updated_at TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_blood_issue (
					bag_no TEXT PRIMARY KEY, inpatient_no TEXT, his_issue_id TEXT, product_name TEXT,
					blood_type TEXT, rh TEXT, volume_text TEXT, ward_code TEXT,
					exec_status TEXT, case_id TEXT, updated_at TEXT, apply_no TEXT,
					task_status TEXT, task_time TEXT
				)""");
		// 存量 SQLite 文件库补列：发血后等待核准 / 已下发输血任务
		ensureColumn("his_blood_issue", "task_status", "TEXT");
		ensureColumn("his_blood_issue", "task_time", "TEXT");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_critical (
					critical_id TEXT PRIMARY KEY, kind TEXT, inpatient_no TEXT, item_name TEXT, result_value TEXT,
					deal_status TEXT, deal_result TEXT, ack_nurse TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_allergy (
					id INTEGER PRIMARY KEY AUTOINCREMENT, patient_id TEXT, inpatient_no TEXT,
					allergen_code TEXT, allergen_name TEXT, reaction TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_surgery (
					surgery_id TEXT PRIMARY KEY, inpatient_no TEXT, surgery_name TEXT, status TEXT,
					scheduled_time TEXT, or_name TEXT, surgeon_name TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_lab_report (
					report_id TEXT PRIMARY KEY, inpatient_no TEXT, apply_no TEXT, his_order_id TEXT,
					report_time TEXT, lab_doctor_name TEXT, source_system TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_lab_result_item (
					id INTEGER PRIMARY KEY AUTOINCREMENT, report_id TEXT, item_code TEXT, item_name TEXT,
					result_value TEXT, result_unit TEXT, ref_range TEXT, abnormal_flag TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_exam_report (
					report_id TEXT PRIMARY KEY, inpatient_no TEXT, apply_no TEXT, exam_code TEXT, exam_name TEXT,
					findings TEXT, conclusion TEXT, report_time TEXT, report_doctor_name TEXT, source_system TEXT
				)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS his_io (
					id TEXT PRIMARY KEY, direction TEXT, action TEXT, path TEXT, success INTEGER,
					http_status INTEGER, detail TEXT, payload TEXT, created_at TEXT
				)""");
	}

	/**
	 * 演示组织：3 科室 × 6 病区（每科 2 病区）字典不变。
	 * 职工按 {@link com.ljq.neusoftmock.domain.DemoCatalog#orgEmployees()}：W01 全量 13 人，其余病区各 3 人。
	 * 启动时先清空职工再灌入，避免旧编制残留。
	 */
	public void seedOrgIfEmpty() {
		upsertDept("D01", "呼吸内科", "DEMO_HOSP");
		upsertDept("D02", "普通外科", "DEMO_HOSP");
		upsertDept("D03", "心血管内科", "DEMO_HOSP");
		upsertWard("W01", "呼吸一病区", "D01");
		upsertWard("W02", "呼吸二病区", "D01");
		upsertWard("W03", "普外一病区", "D02");
		upsertWard("W04", "普外二病区", "D02");
		upsertWard("W05", "心内一病区", "D03");
		upsertWard("W06", "心内二病区", "D03");
		jdbc.update("DELETE FROM his_employee");
		for (Map<String, Object> e : DemoCatalog.orgEmployees()) {
			upsertEmployee(
					String.valueOf(e.get("emplCode")),
					String.valueOf(e.get("emplName")),
					String.valueOf(e.get("deptCode")),
					String.valueOf(e.get("wardCode")),
					String.valueOf(e.get("staffType")));
		}
	}

	public void upsertDept(String code, String name, String hospital) {
		jdbc.update(
				"INSERT INTO his_dept(code,name,hospital_code) VALUES(?,?,?) ON CONFLICT(code) DO UPDATE SET name=excluded.name",
				code, name, hospital);
	}

	public void upsertWard(String code, String name, String dept) {
		jdbc.update(
				"INSERT INTO his_ward(code,name,dept_code) VALUES(?,?,?) ON CONFLICT(code) DO UPDATE SET name=excluded.name, dept_code=excluded.dept_code",
				code, name, dept);
	}

	public void upsertEmployee(String code, String name, String dept, String ward, String type) {
		jdbc.update(
				"""
				INSERT INTO his_employee(empl_code,empl_name,dept_code,ward_code,staff_type) VALUES(?,?,?,?,?)
				ON CONFLICT(empl_code) DO UPDATE SET empl_name=excluded.empl_name, dept_code=excluded.dept_code,
					ward_code=excluded.ward_code, staff_type=excluded.staff_type
				""",
				code, name, dept, ward, type);
	}

	public void upsertPatient(Map<String, Object> m) {
		jdbc.update(
				"""
				INSERT INTO his_patient(patient_id,name,gender,age_text,birth_date,medical_record_no,phone,allergy_text)
				VALUES(?,?,?,?,?,?,?,?)
				ON CONFLICT(patient_id) DO UPDATE SET name=excluded.name, gender=excluded.gender, age_text=excluded.age_text,
					birth_date=excluded.birth_date, medical_record_no=excluded.medical_record_no, phone=excluded.phone,
					allergy_text=COALESCE(excluded.allergy_text, his_patient.allergy_text)
				""",
				str(m, "patientId"), str(m, "patientName"), str(m, "genderName"), str(m, "ageText"),
				str(m, "birthDate"), str(m, "medicalRecordNo"), str(m, "phone"), str(m, "allergyText"));
	}

	public void upsertVisit(Map<String, Object> m, String nursingSync) {
		// 转科报文 to* → 当前床位；普通报文直接 ward*/dept*/bed*
		String inp = first(m, "inpatientNo");
		jdbc.update(
				"""
				INSERT INTO his_visit(inpatient_no,patient_id,visit_id,visit_sq_no,ward_code,ward_name,dept_code,dept_name,
					bed_no,room_no,status,diagnosis,diagnosis_code,nurse_level,admit_time,insurance_type,danger_level,nursing_sync)
				VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
				ON CONFLICT(inpatient_no) DO UPDATE SET
					patient_id=excluded.patient_id, visit_id=excluded.visit_id, visit_sq_no=excluded.visit_sq_no,
					ward_code=COALESCE(excluded.ward_code, his_visit.ward_code),
					ward_name=COALESCE(excluded.ward_name, his_visit.ward_name),
					dept_code=COALESCE(excluded.dept_code, his_visit.dept_code),
					dept_name=COALESCE(excluded.dept_name, his_visit.dept_name),
					bed_no=COALESCE(excluded.bed_no, his_visit.bed_no),
					room_no=COALESCE(excluded.room_no, his_visit.room_no),
					status=COALESCE(excluded.status, his_visit.status),
					diagnosis=COALESCE(excluded.diagnosis, his_visit.diagnosis),
					diagnosis_code=COALESCE(excluded.diagnosis_code, his_visit.diagnosis_code),
					nurse_level=COALESCE(excluded.nurse_level, his_visit.nurse_level),
					admit_time=COALESCE(excluded.admit_time, his_visit.admit_time),
					insurance_type=COALESCE(excluded.insurance_type, his_visit.insurance_type),
					danger_level=COALESCE(excluded.danger_level, his_visit.danger_level),
					nursing_sync=excluded.nursing_sync
				""",
				inp, str(m, "patientId"), str(m, "visitId"), first(m, "visitSqNo", "visitId"),
				first(m, "toWardCode", "wardCode"), first(m, "toWardName", "wardName"),
				first(m, "toDeptCode", "deptCode"), first(m, "toDeptName", "deptName"),
				first(m, "toBedNo", "bedNo"), str(m, "roomNo"),
				str(m, "status"), str(m, "diagnosis"),
				str(m, "diagnosisCode"), str(m, "nurseLevel"),
				str(m, "admitTime"), str(m, "insuranceType"), str(m, "dangerLevel"), nursingSync);
	}

	public void patchVisitBed(String inpatientNo, String bedNo) {
		jdbc.update("UPDATE his_visit SET bed_no=? WHERE inpatient_no=?", bedNo, inpatientNo);
	}

	public void upsertOrder(Map<String, Object> m, String nursingSync) {
		String id = str(m, "orderId");
		if (id == null || id.isBlank()) {
			return;
		}
		Object solventRaw = m.containsKey("solvent") ? m.get("solvent") : m.get("isSolvent");
		jdbc.update(
				"""
				INSERT INTO his_order(order_id,inpatient_no,visit_id,item_code,item_name,order_class,order_status,
					review_status,exec_status,nursing_sync,combo_no,combo_seq,recipe_no,recipe_seq,
					long_temp_flag,order_time,freq_code,freq_name,route_code,route_name,priority_code,
					skin_test_required,is_solvent,dose,dose_unit,start_time,barcode)
				VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
				ON CONFLICT(order_id) DO UPDATE SET
					item_code=COALESCE(excluded.item_code, his_order.item_code),
					item_name=COALESCE(excluded.item_name, his_order.item_name),
					order_status=COALESCE(excluded.order_status, his_order.order_status),
					nursing_sync=excluded.nursing_sync,
					combo_no=COALESCE(excluded.combo_no, his_order.combo_no),
					combo_seq=COALESCE(excluded.combo_seq, his_order.combo_seq),
					recipe_no=COALESCE(excluded.recipe_no, his_order.recipe_no),
					recipe_seq=COALESCE(excluded.recipe_seq, his_order.recipe_seq),
					long_temp_flag=COALESCE(excluded.long_temp_flag, his_order.long_temp_flag),
					order_time=COALESCE(excluded.order_time, his_order.order_time),
					freq_code=COALESCE(excluded.freq_code, his_order.freq_code),
					freq_name=COALESCE(excluded.freq_name, his_order.freq_name),
					route_code=COALESCE(excluded.route_code, his_order.route_code),
					route_name=COALESCE(excluded.route_name, his_order.route_name),
					priority_code=COALESCE(excluded.priority_code, his_order.priority_code),
					skin_test_required=COALESCE(excluded.skin_test_required, his_order.skin_test_required),
					is_solvent=COALESCE(excluded.is_solvent, his_order.is_solvent),
					dose=COALESCE(excluded.dose, his_order.dose),
					dose_unit=COALESCE(excluded.dose_unit, his_order.dose_unit),
					start_time=COALESCE(excluded.start_time, his_order.start_time),
					barcode=COALESCE(excluded.barcode, his_order.barcode)
				""",
				id, str(m, "inpatientNo"), str(m, "visitId"), str(m, "itemCode"), str(m, "itemName"),
				str(m, "orderClass"), str(m, "orderStatus"), "PENDING", "PENDING", nursingSync,
				str(m, "comboNo"), intOrNull(m, "comboSeq"),
				str(m, "recipeNo"), first(m, "recipeSeq"),
				str(m, "longTempFlag"), str(m, "orderTime"), str(m, "freqCode"), str(m, "freqName"),
				str(m, "routeCode"), str(m, "routeName"), str(m, "priorityCode"),
				truthyInt(m.get("skinTestRequired")),
				truthyInt(solventRaw),
				str(m, "dose"), str(m, "doseUnit"), str(m, "startTime"), str(m, "barcode"));
	}

	/** 同成组号的医嘱行（含本行）；无成组则只返回自身。 */
	public List<Map<String, Object>> listOrdersByCombo(String comboNo, String fallbackOrderId) {
		if (comboNo != null && !comboNo.isBlank()) {
			return jdbc.query(
					"SELECT * FROM his_order WHERE combo_no=? ORDER BY combo_seq, order_id",
					MAP,
					comboNo.trim());
		}
		if (fallbackOrderId == null || fallbackOrderId.isBlank()) {
			return List.of();
		}
		Map<String, Object> one = findOrder(fallbackOrderId.trim());
		return one == null ? List.of() : List.of(one);
	}

	public void insertBloodApply(Map<String, Object> m) {
		String applyNo = first(m, "applyNo");
		if (applyNo == null || applyNo.isBlank()) {
			return;
		}
		String now = java.time.Instant.now().toString();
		jdbc.update(
				"""
				INSERT INTO his_blood_apply(apply_no,inpatient_no,order_id,product_id,product_code,product_name,
					blood_type,rh,volume_text,status,bag_no,created_at,updated_at)
				VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)
				ON CONFLICT(apply_no) DO UPDATE SET
					order_id=COALESCE(excluded.order_id, his_blood_apply.order_id),
					product_name=excluded.product_name,
					updated_at=excluded.updated_at
				""",
				applyNo, str(m, "inpatientNo"), str(m, "orderId"),
				str(m, "productId"), str(m, "productCode"), str(m, "productName"),
				str(m, "bloodType"), str(m, "rh"), str(m, "volumeText"),
				first(m, "status") == null ? "APPLIED" : first(m, "status"),
				str(m, "bagNo"), now, now);
	}

	public Map<String, Object> findBloodApply(String applyNo) {
		if (applyNo == null || applyNo.isBlank()) {
			return null;
		}
		List<Map<String, Object>> rows = jdbc.query(
				"SELECT * FROM his_blood_apply WHERE apply_no=?", MAP, applyNo.trim());
		return rows.isEmpty() ? null : rows.get(0);
	}

	public List<Map<String, Object>> listBloodApplies(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return List.of();
		}
		return jdbc.query(
				"""
				SELECT * FROM his_blood_apply
				WHERE inpatient_no=?
				ORDER BY created_at DESC, apply_no DESC
				""",
				MAP,
				inpatientNo.trim());
	}

	/** APPLIED→APPROVED 或 APPROVED→CROSSMATCHED；返回更新行数。 */
	public int advanceBloodApply(String applyNo, String fromStatus, String toStatus) {
		if (applyNo == null || applyNo.isBlank() || fromStatus == null || toStatus == null) {
			return 0;
		}
		return jdbc.update(
				"""
				UPDATE his_blood_apply SET status=?, updated_at=?
				WHERE apply_no=? AND UPPER(TRIM(status))=UPPER(?)
				""",
				toStatus.trim().toUpperCase(),
				java.time.Instant.now().toString(),
				applyNo.trim(),
				fromStatus.trim());
	}

	public int markBloodApplyIssued(String applyNo, String bagNo) {
		if (applyNo == null || applyNo.isBlank()) {
			return 0;
		}
		return jdbc.update(
				"""
				UPDATE his_blood_apply SET status='ISSUED', bag_no=?, updated_at=?
				WHERE apply_no=? AND UPPER(TRIM(status))='CROSSMATCHED'
				""",
				bagNo, java.time.Instant.now().toString(), applyNo.trim());
	}

	public void upsertBloodIssue(Map<String, Object> m) {
		String bag = first(m, "bagNo");
		if (bag == null || bag.isBlank()) {
			return;
		}
		jdbc.update(
				"""
				INSERT INTO his_blood_issue(bag_no,inpatient_no,his_issue_id,product_name,blood_type,rh,volume_text,ward_code,exec_status,case_id,updated_at,apply_no,task_status,task_time)
				VALUES(?,?,?,?,?,?,?,?,?,?,?,?,'WAIT_RECEIVE',NULL)
				ON CONFLICT(bag_no) DO UPDATE SET
					inpatient_no=excluded.inpatient_no,
					his_issue_id=COALESCE(excluded.his_issue_id, his_blood_issue.his_issue_id),
					product_name=COALESCE(excluded.product_name, his_blood_issue.product_name),
					blood_type=COALESCE(excluded.blood_type, his_blood_issue.blood_type),
					rh=COALESCE(excluded.rh, his_blood_issue.rh),
					volume_text=COALESCE(excluded.volume_text, his_blood_issue.volume_text),
					ward_code=COALESCE(excluded.ward_code, his_blood_issue.ward_code),
					apply_no=COALESCE(excluded.apply_no, his_blood_issue.apply_no),
					task_status=COALESCE(his_blood_issue.task_status, excluded.task_status),
					updated_at=excluded.updated_at
				""",
				bag, str(m, "inpatientNo"), str(m, "hisIssueId"),
				str(m, "productName"), str(m, "bloodType"), str(m, "rh"),
				str(m, "volumeText"), str(m, "wardCode"),
				first(m, "execStatus") == null ? "ISSUED" : first(m, "execStatus"),
				str(m, "caseId"), java.time.Instant.now().toString(), str(m, "applyNo"));
		String applyNo = str(m, "applyNo");
		if (applyNo != null) {
			markBloodApplyIssued(applyNo, bag);
		}
	}

	public int markBloodExec(String bagNo, String caseId, String status) {
		if ((bagNo == null || bagNo.isBlank()) && (caseId == null || caseId.isBlank())) {
			return 0;
		}
		if (bagNo != null && !bagNo.isBlank()) {
			return jdbc.update(
					"UPDATE his_blood_issue SET exec_status=?, case_id=COALESCE(?, case_id), updated_at=? WHERE bag_no=?",
					status, caseId, java.time.Instant.now().toString(), bagNo.trim());
		}
		return jdbc.update(
				"UPDATE his_blood_issue SET exec_status=?, updated_at=? WHERE case_id=?",
				status, java.time.Instant.now().toString(), caseId.trim());
	}

	/** 护理发血核对回写（RECEIVE=9）：进入待下发输血任务。 */
	public int markBloodTaskReceived(String bagNo) {
		if (bagNo == null || bagNo.isBlank()) return 0;
		return jdbc.update(
				"UPDATE his_blood_issue SET task_status='WAIT_DISPATCH', updated_at=? WHERE bag_no=? AND (task_status IS NULL OR task_status='WAIT_RECEIVE')",
				java.time.Instant.now().toString(), bagNo.trim());
	}

	/** 已下发输血任务（可带计划输血时间）。 */
	public int markBloodTaskDispatched(String bagNo, String taskTime) {
		if (bagNo == null || bagNo.isBlank()) return 0;
		return jdbc.update(
				"UPDATE his_blood_issue SET task_status='DISPATCHED', task_time=COALESCE(?, task_time), updated_at=? WHERE bag_no=?",
				taskTime, java.time.Instant.now().toString(), bagNo.trim());
	}

	public Map<String, Object> findBloodByBag(String bagNo) {
		if (bagNo == null || bagNo.isBlank()) {
			return null;
		}
		List<Map<String, Object>> rows = jdbc.query(
				"SELECT * FROM his_blood_issue WHERE bag_no=?", MAP, bagNo.trim());
		return rows.isEmpty() ? null : rows.get(0);
	}

	/** 某在院病人已发血袋（扫码卡用；新发在前）。 */
	public List<Map<String, Object>> listBloodIssues(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return List.of();
		}
		return jdbc.query(
				"""
				SELECT bag_no, product_name, blood_type, rh, volume_text, exec_status, his_issue_id
				FROM his_blood_issue
				WHERE inpatient_no=?
				ORDER BY updated_at DESC, bag_no DESC
				""",
				MAP,
				inpatientNo.trim());
	}

	public Map<String, Object> findOrder(String orderId) {
		if (orderId == null || orderId.isBlank()) {
			return null;
		}
		List<Map<String, Object>> rows = jdbc.query(
				"SELECT * FROM his_order WHERE order_id=?", MAP, orderId.trim());
		return rows.isEmpty() ? null : rows.get(0);
	}

	public Map<String, Object> findExecPlan(String execPlanId) {
		if (execPlanId == null || execPlanId.isBlank()) {
			return null;
		}
		List<Map<String, Object>> rows = jdbc.query(
				"SELECT * FROM his_exec_plan WHERE exec_plan_id=?", MAP, execPlanId.trim());
		return rows.isEmpty() ? null : rows.get(0);
	}

	public int markReviewed(String orderId, String status, String reviewer, String remark, String at) {
		return jdbc.update(
				"""
				UPDATE his_order SET review_status=?, reviewer=?, review_remark=?, review_time=?
				WHERE order_id=?
				""",
				status, reviewer, remark, at, orderId);
	}

	public void upsertExecPlan(Map<String, Object> m) {
		String id = str(m, "execPlanId");
		if (id == null || id.isBlank()) {
			return;
		}
		jdbc.update(
				"""
				INSERT INTO his_exec_plan(exec_plan_id,order_id,inpatient_no,barcode,item_name,exec_status,planned_exec_time)
				VALUES(?,?,?,?,?,?,?)
				ON CONFLICT(exec_plan_id) DO UPDATE SET exec_status=excluded.exec_status
				""",
				id, str(m, "orderId"), str(m, "inpatientNo"), str(m, "barcode"),
				str(m, "itemName"), first(m, "execStatus") == null ? "PENDING" : first(m, "execStatus"),
				str(m, "plannedExecTime"));
	}

	public int markExecDone(String execPlanId, String status, String nurse, String at) {
		return markExecDone(execPlanId, status, nurse, at, null, null);
	}

	public int markExecDone(String execPlanId, String status, String nurse, String at, String skinResult) {
		return markExecDone(execPlanId, status, nurse, at, skinResult, null);
	}

	/**
	 * 护理执行回写。输液可两次：execTimes=1 + STARTED，再 execTimes=2 + DONE。
	 */
	public int markExecDone(
			String execPlanId, String status, String nurse, String at, String skinResult, Integer execTimes
	) {
		if (execPlanId == null || execPlanId.isBlank()) {
			return 0;
		}
		int n;
		if (skinResult != null && !skinResult.isBlank()) {
			n = jdbc.update(
					"""
					UPDATE his_exec_plan SET exec_status=?, exec_nurse=?, exec_time=?, skin_result=?,
						exec_times=COALESCE(?, exec_times) WHERE exec_plan_id=?
					""",
					status, nurse, at, skinResult, execTimes, execPlanId.trim());
		} else {
			n = jdbc.update(
					"""
					UPDATE his_exec_plan SET exec_status=?, exec_nurse=?, exec_time=?,
						exec_times=COALESCE(?, exec_times) WHERE exec_plan_id=?
					""",
					status, nurse, at, execTimes, execPlanId.trim());
		}
		if (n > 0) {
			jdbc.update(
					"""
					UPDATE his_order SET exec_status=? WHERE order_id=(
						SELECT order_id FROM his_exec_plan WHERE exec_plan_id=?)
					""",
					status, execPlanId.trim());
		}
		return n;
	}

	public void upsertCritical(Map<String, Object> m, String kind) {
		String id = str(m, "criticalId");
		if (id == null || id.isBlank()) {
			return;
		}
		jdbc.update(
				"""
				INSERT INTO his_critical(critical_id,kind,inpatient_no,item_name,result_value,deal_status)
				VALUES(?,?,?,?,?,?)
				ON CONFLICT(critical_id) DO UPDATE SET result_value=excluded.result_value
				""",
				id, kind, str(m, "inpatientNo"), str(m, "itemName"), str(m, "resultValue"), "OPEN");
	}

	public int markCriticalDeal(String criticalId, String result, String nurse) {
		return jdbc.update(
				"UPDATE his_critical SET deal_status='DEALT', deal_result=?, ack_nurse=? WHERE critical_id=?",
				result, nurse, criticalId);
	}

	public void insertAllergy(Map<String, Object> m) {
		jdbc.update(
				"INSERT INTO his_allergy(patient_id,inpatient_no,allergen_code,allergen_name,reaction) VALUES(?,?,?,?,?)",
				str(m, "patientId"), str(m, "inpatientNo"), str(m, "allergenCode"),
				str(m, "allergenName"), str(m, "reaction"));
	}

	public void upsertSurgery(Map<String, Object> m) {
		String id = first(m, "surgeryId");
		if (id == null || id.isBlank()) {
			return;
		}
		jdbc.update(
				"""
				INSERT INTO his_surgery(surgery_id,inpatient_no,surgery_name,status,scheduled_time,or_name,surgeon_name)
				VALUES(?,?,?,?,?,?,?)
				ON CONFLICT(surgery_id) DO UPDATE SET
					surgery_name=excluded.surgery_name, status=excluded.status,
					scheduled_time=excluded.scheduled_time, or_name=excluded.or_name,
					surgeon_name=excluded.surgeon_name
				""",
				id,
				str(m, "inpatientNo"),
				str(m, "surgeryName"),
				first(m, "status") == null ? "SCHEDULED" : first(m, "status"),
				str(m, "scheduledTime"),
				str(m, "orName"),
				str(m, "surgeonName"));
	}

	public Map<String, Object> findSurgery(String surgeryId) {
		if (surgeryId == null || surgeryId.isBlank()) {
			return null;
		}
		List<Map<String, Object>> rows = jdbc.query(
				"SELECT * FROM his_surgery WHERE surgery_id=? LIMIT 1", MAP, surgeryId.trim());
		return rows.isEmpty() ? null : rows.get(0);
	}

	/** 该病人最近一条未取消手术。 */
	public Map<String, Object> findLatestOpenSurgery(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return null;
		}
		List<Map<String, Object>> rows = jdbc.query(
				"""
				SELECT * FROM his_surgery
				WHERE inpatient_no=? AND UPPER(COALESCE(status,'')) NOT IN ('CANCELLED','CANCEL','VOID')
				ORDER BY surgery_id DESC LIMIT 1
				""",
				MAP,
				inpatientNo.trim());
		return rows.isEmpty() ? null : rows.get(0);
	}

	public List<Map<String, Object>> listSurgeries(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return jdbc.query("SELECT * FROM his_surgery ORDER BY surgery_id DESC", MAP);
		}
		return jdbc.query(
				"SELECT * FROM his_surgery WHERE inpatient_no=? ORDER BY surgery_id DESC",
				MAP,
				inpatientNo.trim());
	}

	public void upsertLabReport(Map<String, Object> m) {
		String id = str(m, "reportId");
		if (id == null || id.isBlank()) {
			return;
		}
		jdbc.update(
				"""
				INSERT INTO his_lab_report(report_id,inpatient_no,apply_no,his_order_id,report_time,lab_doctor_name,source_system)
				VALUES(?,?,?,?,?,?,?)
				ON CONFLICT(report_id) DO UPDATE SET
					apply_no=excluded.apply_no, report_time=excluded.report_time,
					lab_doctor_name=excluded.lab_doctor_name, source_system=excluded.source_system
				""",
				id, str(m, "inpatientNo"), str(m, "applyNo"), str(m, "hisOrderId"),
				str(m, "reportTime"), str(m, "labDoctorName"), first(m, "sourceSystem") == null ? "LIS" : first(m, "sourceSystem"));
		jdbc.update("DELETE FROM his_lab_result_item WHERE report_id=?", id);
		Object items = m.get("items");
		if (!(items instanceof List<?> list)) {
			return;
		}
		for (Object o : list) {
			if (!(o instanceof Map<?, ?> raw)) {
				continue;
			}
			Map<String, Object> it = new LinkedHashMap<>();
			raw.forEach((k, v) -> it.put(String.valueOf(k), v));
			jdbc.update(
					"""
					INSERT INTO his_lab_result_item(report_id,item_code,item_name,result_value,result_unit,ref_range,abnormal_flag)
					VALUES(?,?,?,?,?,?,?)
					""",
					id, str(it, "itemCode"), str(it, "itemName"), str(it, "resultValue"),
					first(it, "resultUnit", "unit"), str(it, "refRange"), first(it, "abnormalFlag", "resultFlag"));
		}
	}

	public void upsertExamReport(Map<String, Object> m) {
		String id = str(m, "reportId");
		if (id == null || id.isBlank()) {
			return;
		}
		jdbc.update(
				"""
				INSERT INTO his_exam_report(report_id,inpatient_no,apply_no,exam_code,exam_name,findings,conclusion,
					report_time,report_doctor_name,source_system)
				VALUES(?,?,?,?,?,?,?,?,?,?)
				ON CONFLICT(report_id) DO UPDATE SET
					exam_code=excluded.exam_code, exam_name=excluded.exam_name, findings=excluded.findings,
					conclusion=excluded.conclusion, report_time=excluded.report_time,
					report_doctor_name=excluded.report_doctor_name
				""",
				id, str(m, "inpatientNo"), str(m, "applyNo"),
				str(m, "examCode"), str(m, "examName"),
				str(m, "findings"), str(m, "conclusion"), str(m, "reportTime"),
				str(m, "reportDoctorName"), first(m, "sourceSystem") == null ? "PACS" : first(m, "sourceSystem"));
	}

	public Map<String, Object> scanCards(String inpatientNo) {
		Map<String, Object> out = new LinkedHashMap<>();
		Map<String, Object> visit = findVisit(inpatientNo);
		if (visit == null) {
			out.put("found", false);
			return out;
		}
		out.put("found", true);
		out.put("patientName", visit.get("patient_name"));
		out.put("inpatientNo", visit.get("inpatient_no"));
		out.put("bedNo", visit.get("bed_no"));
		List<Map<String, Object>> bags = new ArrayList<>();
		for (Map<String, Object> row : listBloodIssues(inpatientNo)) {
			String bagNo = str(row, "bag_no");
			if (bagNo == null || bagNo.isBlank()) {
				continue;
			}
			// 输血结束后不再展示血袋扫码卡（结束任务已完成，码可去掉）
			String exec = str(row, "exec_status");
			if (exec != null) {
				String st = exec.trim().toUpperCase();
				if ("DONE".equals(st)) {
					continue;
				}
			}
			Map<String, Object> bag = new LinkedHashMap<>();
			bag.put("bagNo", bagNo);
			bag.put("productName", row.get("product_name"));
			bag.put("bloodType", row.get("blood_type"));
			bag.put("rh", row.get("rh"));
			bag.put("volumeText", row.get("volume_text"));
			bag.put("execStatus", row.get("exec_status"));
			bags.add(bag);
		}
		out.put("bloodBags", bags);
		return out;
	}

	public void insertIo(String id, String direction, String action, String path, boolean ok, int http, String detail, String payload) {
		jdbc.update(
				"INSERT INTO his_io(id,direction,action,path,success,http_status,detail,payload,created_at) VALUES(?,?,?,?,?,?,?,?,datetime('now'))",
				id, direction, action, path, ok ? 1 : 0, http, clip(detail, 2000), clip(payload, 8000));
	}

	/** 清空收发流水，保留科室/就诊/医嘱等业务账。 */
	public int clearIo() {
		Integer n = jdbc.queryForObject("SELECT COUNT(1) FROM his_io", Integer.class);
		jdbc.update("DELETE FROM his_io");
		return n == null ? 0 : n;
	}

	/** 清空病人/就诊/医嘱/执行单/危急值/过敏/收发，保留科室病区人员与绑定配置。 */
	public int clearClinical() {
		int n = 0;
		n += deleteAll("his_lab_result_item");
		n += deleteAll("his_lab_report");
		n += deleteAll("his_exam_report");
		n += deleteAll("his_exec_plan");
		n += deleteAll("his_blood_issue");
		n += deleteAll("his_blood_apply");
		n += deleteAll("his_order");
		n += deleteAll("his_critical");
		n += deleteAll("his_allergy");
		n += deleteAll("his_surgery");
		n += deleteAll("his_visit");
		n += deleteAll("his_patient");
		n += deleteAll("his_io");
		return n;
	}

	/**
	 * 清空临床业务（医嘱/执行单/发药/输血/危急值/手术/检验检查/收发），
	 * 保留已推送的病人（his_patient）、就诊（his_visit，含病区床位与在院状态）、
	 * 过敏（his_allergy）与科室病区人员，便于不重新入院直接重开医嘱。
	 */
	public int clearClinicalBusiness() {
		int n = 0;
		n += deleteAll("his_lab_result_item");
		n += deleteAll("his_lab_report");
		n += deleteAll("his_exam_report");
		n += deleteAll("his_exec_plan");
		n += deleteAll("his_blood_issue");
		n += deleteAll("his_blood_apply");
		n += deleteAll("his_order");
		n += deleteAll("his_critical");
		n += deleteAll("his_surgery");
		n += deleteAll("his_io");
		return n;
	}

	private int deleteAll(String table) {
		final String sql = switch (table) {
			case "his_order" -> "DELETE FROM his_order";
			case "his_exec_plan" -> "DELETE FROM his_exec_plan";
			case "his_blood_apply" -> "DELETE FROM his_blood_apply";
			case "his_blood_issue" -> "DELETE FROM his_blood_issue";
			case "his_critical" -> "DELETE FROM his_critical";
			case "his_allergy" -> "DELETE FROM his_allergy";
			case "his_surgery" -> "DELETE FROM his_surgery";
			case "his_visit" -> "DELETE FROM his_visit";
			case "his_patient" -> "DELETE FROM his_patient";
			case "his_io" -> "DELETE FROM his_io";
			case "his_lab_report" -> "DELETE FROM his_lab_report";
			case "his_lab_result_item" -> "DELETE FROM his_lab_result_item";
			case "his_exam_report" -> "DELETE FROM his_exam_report";
			case "his_dept" -> "DELETE FROM his_dept";
			case "his_ward" -> "DELETE FROM his_ward";
			case "his_employee" -> "DELETE FROM his_employee";
			default -> throw new IllegalArgumentException("deleteAll: table not in whitelist: " + table);
		};
		return jdbc.update(sql);
	}

	public List<Map<String, Object>> listDepts() {
		return jdbc.query("SELECT * FROM his_dept ORDER BY code", MAP);
	}

	public List<Map<String, Object>> listWards() {
		return jdbc.query("SELECT * FROM his_ward ORDER BY code", MAP);
	}

	public List<Map<String, Object>> listEmployees() {
		return jdbc.query("SELECT * FROM his_employee ORDER BY empl_code", MAP);
	}

	public List<Map<String, Object>> listVisits() {
		return jdbc.query(
				"""
				SELECT v.*, p.name AS patient_name, p.gender, p.age_text
				FROM his_visit v LEFT JOIN his_patient p ON p.patient_id=v.patient_id
				ORDER BY v.inpatient_no DESC
				""",
				MAP);
	}

	public Map<String, Object> findVisit(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return null;
		}
		List<Map<String, Object>> rows = jdbc.query(
				"""
				SELECT v.*, p.name AS patient_name, p.gender, p.age_text, p.birth_date, p.phone, p.allergy_text,
					p.medical_record_no
				FROM his_visit v LEFT JOIN his_patient p ON p.patient_id=v.patient_id
				WHERE v.inpatient_no=?
				""",
				MAP, inpatientNo.trim());
		return rows.isEmpty() ? null : rows.get(0);
	}

	public List<Map<String, Object>> listOrders() {
		return listOrders(null);
	}

	public List<Map<String, Object>> listOrders(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return jdbc.query(
					"SELECT * FROM his_order ORDER BY CASE WHEN combo_seq IS NULL THEN 1 ELSE 0 END, combo_no, combo_seq, order_id",
					MAP);
		}
		return jdbc.query(
				"SELECT * FROM his_order WHERE inpatient_no=? ORDER BY CASE WHEN combo_seq IS NULL THEN 1 ELSE 0 END, combo_no, combo_seq, order_id",
				MAP,
				inpatientNo.trim());
	}

	public List<Map<String, Object>> listExecPlans() {
		return jdbc.query("SELECT * FROM his_exec_plan ORDER BY exec_plan_id DESC", MAP);
	}

	public List<Map<String, Object>> listExecPlansByOrder(String orderId) {
		if (orderId == null || orderId.isBlank()) {
			return List.of();
		}
		return jdbc.query("SELECT * FROM his_exec_plan WHERE order_id=? ORDER BY exec_plan_id DESC", MAP, orderId.trim());
	}

	public List<Map<String, Object>> listExecPlansByInpatient(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return listExecPlans();
		}
		return jdbc.query("SELECT * FROM his_exec_plan WHERE inpatient_no=? ORDER BY exec_plan_id DESC", MAP, inpatientNo.trim());
	}

	public List<Map<String, Object>> orderTree(String inpatientNo) {
		List<Map<String, Object>> orders = listOrders(inpatientNo);
		List<Map<String, Object>> plans = listExecPlansByInpatient(inpatientNo);
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> o : orders) {
			Map<String, Object> row = new LinkedHashMap<>(o);
			String oid = String.valueOf(o.get("order_id"));
			List<Map<String, Object>> kids = new ArrayList<>();
			for (Map<String, Object> p : plans) {
				if (oid.equals(String.valueOf(p.get("order_id")))) {
					kids.add(p);
				}
			}
			row.put("execPlans", kids);
			out.add(row);
		}
		return out;
	}

	public List<Map<String, Object>> listCriticals() {
		return listCriticals(null);
	}

	public List<Map<String, Object>> listCriticals(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return jdbc.query("SELECT * FROM his_critical ORDER BY critical_id DESC", MAP);
		}
		return jdbc.query("SELECT * FROM his_critical WHERE inpatient_no=? ORDER BY critical_id DESC", MAP, inpatientNo.trim());
	}

	public List<Map<String, Object>> listLabReports(String inpatientNo) {
		List<Map<String, Object>> heads;
		if (inpatientNo == null || inpatientNo.isBlank()) {
			heads = jdbc.query("SELECT * FROM his_lab_report ORDER BY report_time DESC, report_id DESC", MAP);
		} else {
			heads = jdbc.query(
					"SELECT * FROM his_lab_report WHERE inpatient_no=? ORDER BY report_time DESC, report_id DESC",
					MAP, inpatientNo.trim());
		}
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> h : heads) {
			Map<String, Object> row = new LinkedHashMap<>(h);
			row.put("items", jdbc.query(
					"SELECT * FROM his_lab_result_item WHERE report_id=? ORDER BY id",
					MAP, String.valueOf(h.get("report_id"))));
			out.add(row);
		}
		return out;
	}

	public List<Map<String, Object>> listExamReports(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return jdbc.query("SELECT * FROM his_exam_report ORDER BY report_time DESC, report_id DESC", MAP);
		}
		return jdbc.query(
				"SELECT * FROM his_exam_report WHERE inpatient_no=? ORDER BY report_time DESC, report_id DESC",
				MAP, inpatientNo.trim());
	}

	public List<Map<String, Object>> listAllergies() {
		return listAllergies(null);
	}

	public List<Map<String, Object>> listAllergies(String inpatientNo) {
		if (inpatientNo == null || inpatientNo.isBlank()) {
			return jdbc.query("SELECT * FROM his_allergy ORDER BY id DESC", MAP);
		}
		return jdbc.query("SELECT * FROM his_allergy WHERE inpatient_no=? ORDER BY id DESC", MAP, inpatientNo.trim());
	}

	public List<Map<String, Object>> listIo(String direction, int limit) {
		int n = Math.min(Math.max(limit, 1), 200);
		if (direction == null || direction.isBlank()) {
			return jdbc.query("SELECT * FROM his_io ORDER BY created_at DESC LIMIT ?", MAP, n);
		}
		return jdbc.query("SELECT * FROM his_io WHERE direction=? ORDER BY created_at DESC LIMIT ?", MAP, direction, n);
	}

	private static final RowMapper<Map<String, Object>> MAP = (rs, i) -> {
		var meta = rs.getMetaData();
		Map<String, Object> row = new LinkedHashMap<>();
		for (int c = 1; c <= meta.getColumnCount(); c++) {
			row.put(meta.getColumnLabel(c), rs.getObject(c));
		}
		return row;
	};

	public static String str(Map<String, Object> m, String k) {
		if (m == null || m.get(k) == null) {
			return null;
		}
		String s = String.valueOf(m.get(k)).trim();
		return s.isEmpty() || "null".equals(s) ? null : s;
	}

	public static String first(Map<String, Object> m, String... keys) {
		for (String k : keys) {
			String v = str(m, k);
			if (v != null) {
				return v;
			}
		}
		return null;
	}

	public static Integer intOrNull(Map<String, Object> m, String k) {
		String s = str(m, k);
		if (s == null) {
			return null;
		}
		try {
			return Integer.valueOf(s);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static int truthyInt(Object v) {
		if (v instanceof Boolean b) {
			return b ? 1 : 0;
		}
		if (v instanceof Number n) {
			return n.intValue() != 0 ? 1 : 0;
		}
		if (v == null) {
			return 0;
		}
		String s = String.valueOf(v).trim();
		return ("true".equalsIgnoreCase(s) || "1".equals(s) || "Y".equalsIgnoreCase(s)) ? 1 : 0;
	}

	private static String clip(String s, int max) {
		if (s == null) {
			return null;
		}
		return s.length() <= max ? s : s.substring(0, max);
	}

	public List<Map<String, Object>> seedDeptsView() {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> d : listDepts()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("deptId", d.get("code"));
			row.put("deptCode", d.get("code"));
			row.put("deptName", d.get("name"));
			row.put("hospitalCode", d.get("hospital_code"));
			out.add(row);
		}
		return out;
	}

	public List<Map<String, Object>> seedWardsView() {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> w : listWards()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("wardId", w.get("code"));
			row.put("wardCode", w.get("code"));
			row.put("wardName", w.get("name"));
			row.put("deptCode", w.get("dept_code"));
			out.add(row);
		}
		return out;
	}

	public List<Map<String, Object>> seedEmployeesView() {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> e : listEmployees()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("emplCode", e.get("empl_code"));
			row.put("emplName", e.get("empl_name"));
			row.put("deptCode", e.get("dept_code"));
			row.put("wardCode", e.get("ward_code"));
			row.put("staffType", e.get("staff_type"));
			out.add(row);
		}
		return out;
	}
}
