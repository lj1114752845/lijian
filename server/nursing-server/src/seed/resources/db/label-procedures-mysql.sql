-- =============================================================================
-- 标签打印病人列表过程（MySQL）
-- 本文件不要写 DELIMITER；由 createSheetTables / installLabelProcedures / installAllProcedures 安装。
-- 禁止写 DEFINER / SQL SECURITY（由当前 JDBC 用户作定义者；dump 的 root@localhost 在 OB 上会 1449）。
-- 现场实施：可直接在库中改过程体（加列、关联 HIS 视图/字典等），
-- 结果集「列别名」= 腕带布局里绑定的字段名；多出来的列前端原样可用。
-- 恢复默认过程：gradlew installLabelProcedures（或 installAllProcedures）。
--
-- 必选列（别名必须保留，供下拉 value / 打印定位）：
--   cureNo
-- 建议列（默认模板绑定用，可改可增）：
--   displayLabel, bedNo, name, age, gender, genderText, patientId,
--   diagnosis, admitDate, careLevel, careLevelCode, deptName, wardId, dangerLevel
-- =============================================================================

DROP PROCEDURE IF EXISTS usp_label_print_list;

CREATE PROCEDURE usp_label_print_list(IN p_ward_keys TEXT)
BEGIN
	/*
	 * usp_label_print_list — 标签打印（腕带等）可选病人列表
	 *
	 * 用途：按病区范围查出在院就诊，供腕带打印下拉；列别名即绑定字段名。
	 *
	 * 入参：
	 *   p_ward_keys  TEXT  病区键 CSV（lmn_sys_dept.code / his_code，逗号分隔、无空格）
	 *                      为空时返回空结果集（防误查全院）
	 *
	 * 出参：一行一就诊；列别名由实施维护，至少含 cureNo。
	 */
	IF p_ward_keys IS NULL OR TRIM(p_ward_keys) = '' THEN
		SELECT
			CAST(NULL AS CHAR) AS cureNo,
			CAST(NULL AS CHAR) AS displayLabel,
			CAST(NULL AS CHAR) AS bedNo,
			CAST(NULL AS CHAR) AS name,
			CAST(NULL AS CHAR) AS age,
			CAST(NULL AS CHAR) AS gender,
			CAST(NULL AS CHAR) AS genderText,
			CAST(NULL AS CHAR) AS patientId,
			CAST(NULL AS CHAR) AS diagnosis,
			CAST(NULL AS CHAR) AS admitDate,
			CAST(NULL AS CHAR) AS careLevel,
			CAST(NULL AS CHAR) AS careLevelCode,
			CAST(NULL AS CHAR) AS deptName,
			CAST(NULL AS CHAR) AS wardId,
			CAST(NULL AS CHAR) AS dangerLevel
		FROM DUAL
		WHERE 1 = 0;
	ELSE
		SELECT
			v.cure_no AS cureNo,
			CONCAT(
				IFNULL(NULLIF(TRIM(v.bed_no), ''), '-'),
				'床 ',
				IFNULL(NULLIF(TRIM(p.name), ''), IFNULL(v.cure_no, ''))
			) AS displayLabel,
			IFNULL(v.bed_no, '') AS bedNo,
			IFNULL(p.name, '') AS name,
			IFNULL(p.age_text, '') AS age,
			-- 性别归一：sex_code 优先（2/F/女→女，1/M/男→男）；不可判时按 sex 原文（女/F/2、男/M/1）；其余未知
			CASE
				WHEN UPPER(TRIM(IFNULL(p.sex_code, ''))) IN ('2', 'F', '女') THEN 'female'
				WHEN UPPER(TRIM(IFNULL(p.sex_code, ''))) IN ('1', 'M', '男') THEN 'male'
				WHEN UPPER(TRIM(IFNULL(p.sex, ''))) IN ('女', 'F', '2') THEN 'female'
				WHEN UPPER(TRIM(IFNULL(p.sex, ''))) IN ('男', 'M', '1') THEN 'male'
				ELSE 'unknown'
			END AS gender,
			CASE
				WHEN UPPER(TRIM(IFNULL(p.sex_code, ''))) IN ('2', 'F', '女') THEN '女'
				WHEN UPPER(TRIM(IFNULL(p.sex_code, ''))) IN ('1', 'M', '男') THEN '男'
				WHEN UPPER(TRIM(IFNULL(p.sex, ''))) IN ('女', 'F', '2') THEN '女'
				WHEN UPPER(TRIM(IFNULL(p.sex, ''))) IN ('男', 'M', '1') THEN '男'
				ELSE '未知'
			END AS genderText,
			IFNULL(v.patient_id, '') AS patientId,
			IFNULL(NULLIF(TRIM(v.main_diag), ''), IFNULL(v.in_diag, '')) AS diagnosis,
			DATE_FORMAT(v.in_time, '%Y-%m-%d') AS admitDate,
			IFNULL(v.nurse_level, '') AS careLevelCode,
			IFNULL(v.nurse_level, '') AS careLevel,
			IFNULL(v.dept_name, '') AS deptName,
			IFNULL(v.ward_code, '') AS wardId,
			CASE IFNULL(v.danger_level, '')
				WHEN 'DANGER' THEN '病危'
				WHEN 'SERIOUS' THEN '病重'
				ELSE ''
			END AS dangerLevel
		FROM lmn_visit v
		INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
		LEFT JOIN lmn_sys_dept d ON UPPER(d.type) = 'WARD'
			AND d.enabled = 1
			AND (d.his_code = v.ward_code OR d.code = v.ward_code)
		WHERE UPPER(TRIM(v.status)) IN ('IN', 'WARD_IN', 'TRANSFER', 'CANCEL_WARD_OUT', '0')
			AND v.cure_no IS NOT NULL
			AND TRIM(v.cure_no) <> ''
			AND (
				FIND_IN_SET(v.ward_code, p_ward_keys) > 0
				OR FIND_IN_SET(d.code, p_ward_keys) > 0
				OR FIND_IN_SET(d.his_code, p_ward_keys) > 0
			)
		ORDER BY COALESCE(d.sort_order, 9999), v.ward_code, v.bed_no, v.id;
	END IF;
END;
