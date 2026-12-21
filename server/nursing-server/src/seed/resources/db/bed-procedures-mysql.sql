-- =============================================================================
-- 床位卡行数据过程（MySQL / OceanBase MySQL 模式）
-- 本文件不要写 DELIMITER；由 createSheetTables / installBedProcedures / installAllProcedures 安装。
-- 禁止写 DEFINER / SQL SECURITY（由当前 JDBC 用户作定义者；dump 的 root@localhost 在 OB 上会 1449）。
-- 现场实施：可直接在库中改过程体（字段、过滤、关联 HIS 视图等），
-- 只要结果集保留下方「契约列」名，Java 侧无需改包。多出的列会被忽略。
-- 恢复默认过程：gradlew installBedProcedures（或 installAllProcedures；勿用带 DEFINER 的 dump）。
--
-- 契约列（别名必须一致）：
--   visit_id, patient_id, bed_no, patient_name, age_text, sex, cure_no,
--   in_diag, main_diag, in_time, nurse_level, status, ward_code, ward_dept_code,
--   insurance_type, risk_tags, dept_code, dept_name, admit_source, danger_level,
--   duty_doctor_emp_no, duty_doctor_name, duty_nurse_emp_no, duty_nurse_name
--
-- 性能 / 兼容约定：
-- - 不对 v.status / d.type 套 UPPER/TRIM（由写入方规范化）。
-- - 禁止建临时表：OceanBase/OBProxy 常报 1235 不支持该语法。
-- - 病区 CSV 用 FIND_IN_SET（单病区 keys 很少；Java 侧 joinToString 无空格）。
-- - 入参字符串统一 CAST 为 utf8mb4_unicode_ci，避免与表列 collation 混用报 1267。
-- =============================================================================

DROP PROCEDURE IF EXISTS usp_bed_board_list;
DROP PROCEDURE IF EXISTS usp_bed_board_recent_out;
DROP PROCEDURE IF EXISTS usp_bed_visit_by_cure;

CREATE PROCEDURE usp_bed_board_list(IN p_ward_keys TEXT)
BEGIN
	/*
	 * usp_bed_board_list — 床位卡一览行数据
	 *
	 * 用途：按病区范围查出当前在床（及约定状态）就诊列表，供床位看板展示。
	 *
	 * 入参：
	 *   p_ward_keys  TEXT  病区键 CSV（lmn_sys_dept.code / his_code，逗号分隔）
	 *                      为空时返回空结果集（防误查全院）
	 *
	 * 出参：一行一床/一就诊，列名见本文件头「契约列」。
	 */
	DECLARE v_ward_keys VARCHAR(4000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
	SET v_ward_keys = CAST(TRIM(IFNULL(p_ward_keys, '')) AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci;

	IF v_ward_keys IS NULL OR v_ward_keys = '' THEN
		SELECT
			v.id AS visit_id,
			v.patient_id,
			v.bed_no,
			p.name AS patient_name,
			p.age_text,
			p.sex,
			v.cure_no,
			v.in_diag,
			v.main_diag,
			v.in_time,
			v.nurse_level,
			v.status,
			v.ward_code,
			CAST(NULL AS CHAR) AS ward_dept_code,
			v.insurance_type,
			v.risk_tags,
			v.dept_code,
			v.dept_name,
			v.admit_source,
			v.danger_level,
			v.duty_doctor_emp_no,
			v.duty_doctor_name,
			v.duty_nurse_emp_no,
			v.duty_nurse_name
		FROM lmn_visit v
		INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
		WHERE 1 = 0;
	ELSE
		SELECT
			v.id AS visit_id,
			v.patient_id,
			v.bed_no,
			p.name AS patient_name,
			p.age_text,
			p.sex,
			v.cure_no,
			v.in_diag,
			v.main_diag,
			v.in_time,
			v.nurse_level,
			v.status,
			v.ward_code,
			d.code AS ward_dept_code,
			v.insurance_type,
			v.risk_tags,
			v.dept_code,
			v.dept_name,
			v.admit_source,
			v.danger_level,
			v.duty_doctor_emp_no,
			v.duty_doctor_name,
			v.duty_nurse_emp_no,
			v.duty_nurse_name
		FROM lmn_visit v
		INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
		LEFT JOIN lmn_sys_dept d ON d.type = 'WARD'
			AND d.enabled = 1
			AND (d.his_code = v.ward_code OR d.code = v.ward_code)
		WHERE v.status IN ('IN', 'WARD_IN', 'TRANSFER', 'CANCEL_WARD_OUT', '0')
			AND (
				FIND_IN_SET(v.ward_code, v_ward_keys) > 0
				OR FIND_IN_SET(d.code, v_ward_keys) > 0
				OR FIND_IN_SET(d.his_code, v_ward_keys) > 0
			)
		ORDER BY IFNULL(d.sort_order, 9999), v.ward_code, v.bed_no, v.id;
	END IF;
END;

CREATE PROCEDURE usp_bed_board_recent_out(
	IN p_ward_keys TEXT,
	IN p_out_from DATETIME,
	IN p_out_to DATETIME
)
BEGIN
	/*
	 * usp_bed_board_recent_out — 近期出院就诊（补录用）
	 *
	 * 用途：床位卡「近期出院」模式；按病区 + 出院时间闭区间查询 OUT 就诊。
	 * 契约列与 usp_bed_board_list 相同。
	 *
	 * 入参：
	 *   p_ward_keys  TEXT      病区键 CSV（空则空结果）
	 *   p_out_from   DATETIME  出院时间起（含）
	 *   p_out_to     DATETIME  出院时间止（含）
	 */
	DECLARE v_ward_keys VARCHAR(4000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
	SET v_ward_keys = CAST(TRIM(IFNULL(p_ward_keys, '')) AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci;

	IF v_ward_keys IS NULL OR v_ward_keys = ''
		OR p_out_from IS NULL OR p_out_to IS NULL THEN
		SELECT
			v.id AS visit_id,
			v.patient_id,
			v.bed_no,
			p.name AS patient_name,
			p.age_text,
			p.sex,
			v.cure_no,
			v.in_diag,
			v.main_diag,
			v.in_time,
			v.nurse_level,
			v.status,
			v.ward_code,
			CAST(NULL AS CHAR) AS ward_dept_code,
			v.insurance_type,
			v.risk_tags,
			v.dept_code,
			v.dept_name,
			v.admit_source,
			v.danger_level,
			v.duty_doctor_emp_no,
			v.duty_doctor_name,
			v.duty_nurse_emp_no,
			v.duty_nurse_name
		FROM lmn_visit v
		INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
		WHERE 1 = 0;
	ELSE
		SELECT
			v.id AS visit_id,
			v.patient_id,
			v.bed_no,
			p.name AS patient_name,
			p.age_text,
			p.sex,
			v.cure_no,
			v.in_diag,
			v.main_diag,
			v.in_time,
			v.nurse_level,
			v.status,
			v.ward_code,
			d.code AS ward_dept_code,
			v.insurance_type,
			v.risk_tags,
			v.dept_code,
			v.dept_name,
			v.admit_source,
			v.danger_level,
			v.duty_doctor_emp_no,
			v.duty_doctor_name,
			v.duty_nurse_emp_no,
			v.duty_nurse_name
		FROM lmn_visit v
		INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
		LEFT JOIN lmn_sys_dept d ON d.type = 'WARD'
			AND d.enabled = 1
			AND (d.his_code = v.ward_code OR d.code = v.ward_code)
		WHERE v.status = 'OUT'
			AND v.out_time IS NOT NULL
			AND v.out_time >= p_out_from
			AND v.out_time <= p_out_to
			AND (
				FIND_IN_SET(v.ward_code, v_ward_keys) > 0
				OR FIND_IN_SET(d.code, v_ward_keys) > 0
				OR FIND_IN_SET(d.his_code, v_ward_keys) > 0
			)
		ORDER BY v.out_time DESC, v.id DESC;
	END IF;
END;

CREATE PROCEDURE usp_bed_visit_by_cure(IN p_cure_no VARCHAR(64))
BEGIN
	/*
	 * usp_bed_visit_by_cure — 按诊疗号取在床就诊
	 *
	 * 用途：顶栏切换病人、扫码定位等，用诊疗号查当前在床（及约定状态）的一条就诊。
	 *
	 * 入参：
	 *   p_cure_no  VARCHAR(64)  诊疗号（空则通常无行）
	 *
	 * 出参：最多 1 行，列名与 usp_bed_board_list 相同（契约列）。
	 */
	DECLARE v_cure_no VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
	SET v_cure_no = CAST(TRIM(IFNULL(p_cure_no, '')) AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci;

	SELECT
		v.id AS visit_id,
		v.patient_id,
		v.bed_no,
		p.name AS patient_name,
		p.age_text,
		p.sex,
		v.cure_no,
		v.in_diag,
		v.main_diag,
		v.in_time,
		v.nurse_level,
		v.status,
		v.ward_code,
		d.code AS ward_dept_code,
		v.insurance_type,
		v.risk_tags,
		v.dept_code,
		v.dept_name,
		v.admit_source,
		v.danger_level,
		v.duty_doctor_emp_no,
		v.duty_doctor_name,
		v.duty_nurse_emp_no,
		v.duty_nurse_name
	FROM lmn_visit v
	INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
	LEFT JOIN lmn_sys_dept d ON d.type = 'WARD'
		AND d.enabled = 1
		AND (d.his_code = v.ward_code OR d.code = v.ward_code)
	WHERE v.status IN ('IN', 'WARD_IN', 'TRANSFER', 'CANCEL_WARD_OUT', '0')
		AND v.cure_no = v_cure_no
	ORDER BY v.id DESC
	LIMIT 1;
END;
