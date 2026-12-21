-- =============================================================================
-- 体温单周查询过程（MySQL）
-- 勿用客户端 DELIMITER；由 createSheetTables / installTempSheetProcedures / installAllProcedures 整段执行。
-- 禁止写 DEFINER / SQL SECURITY（由当前 JDBC 用户作定义者；dump 的 root@localhost 在 OB 上会 1449）。
--
-- 行为约定：按入院日对齐分页周；HIS 推送的生命体征按槽位归并。
-- Java 侧只消费本过程约定的结果集列。
--
-- 结果集约定（顺序固定）：
-- 1) header：1 行
--    hospital_name, title, patient_name, age_text, gender, ward_name, bed_no,
--    inpatient_no, start_date, admit_date, surgery_date
--    · start_date 为实际页起点（入院日 + 7N，对齐后）
--    · surgery_date 为本就诊最早未取消手术任务的计划日（无则空）
-- 2) days：固定 7 行（按 date 升序，day_index=0..6）
--    day_index, date, hospital_day, post_op_day, stool, urine_volume_ml,
--    weight_kg, weight_note, height_cm, abdominal_cm, intake_ml, output_ml,
--    drainage_ml, allergy_drugs
--    · post_op_day 由 surgery_date 推算（手术当日=0）；尿量仅 urine_volume_ml
--    · 已取消「小便次数」与腹围录入；abdominal_cm 固定 NULL（开发阶段无历史 abd 可读）
-- 3) slots：按天×时点 2/6/10/14/18/22（slot_index 0..5；标签为 4 小时格中心）
--    day_index, slot_index, date, hour, group_id, record_time, create_time,
--    status, temperature, temperature2, temp_route,
--    pulse, respiration, heart_rate, pain_score, pain_score_after, sbp, dbp, spo2
--    · 同一 (day_index,slot_index) 可多行（多组，每组一行）；create_time 倒序
--    · 无实测时仍返回 1 行（group_id 空）；满周约 7×6 格
--    · 半开区间 [页起, 页起+7)；格子区间 [标签-2, 标签+2)，全部落当天
-- 4) events：0..N 行
--    day_index, slot_index, date, hour, record_time, text
-- =============================================================================

DROP PROCEDURE IF EXISTS usp_temp_sheet_week;

CREATE PROCEDURE usp_temp_sheet_week(
	IN p_cure_no VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
	IN p_start_date DATE
)
BEGIN
	/*
	 * usp_temp_sheet_week — 按入院锚点取一周体温单数据
	 *
	 * 页起点：admit + floor((req-admit)/7)*7；无入院日则直接用请求日。
	 * 时点归桶：按半开区间落到 (day_index, slot)。
	 *
	 * 入参：
	 *   p_cure_no     VARCHAR(64)  诊疗号
	 *   p_start_date  DATE         请求日（任意落在该页内即可）
	 *                              pageStart = admit + floor((req-admit)/7)*7
	 *                              区间 [pageStart, pageStart+7)
	 *
	 * 出参结果集：header → days → slots → events（顺序勿改）
	 */
	DECLARE v_end DATE;
	DECLARE v_start DATE;
	DECLARE v_admit DATE;
	DECLARE v_admit_dt DATETIME;
	DECLARE v_surgery DATE;
	DECLARE v_hosp_name VARCHAR(200) DEFAULT '';

	IF p_cure_no IS NULL OR TRIM(p_cure_no) = '' THEN
		SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'p_cure_no required';
	END IF;
	IF p_start_date IS NULL THEN
		SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'p_start_date required';
	END IF;

	SELECT IFNULL(NULLIF(TRIM(cfg_value), ''), '') INTO v_hosp_name
	FROM lmn_sys_config
	WHERE cfg_group = 'HOSPITAL' AND cfg_key = 'HOSPITAL_NAME' AND enabled = 1
	LIMIT 1;

	SELECT v.in_time INTO v_admit_dt
	FROM lmn_visit v
	WHERE v.cure_no = TRIM(p_cure_no)
	LIMIT 1;
	SET v_admit = DATE(v_admit_dt);

	-- 手术日：本就诊最早未取消手术的排期日（以 lmn_surgery 台账为准，不再由任务反推）
	SELECT DATE(MIN(s.scheduled_time)) INTO v_surgery
	FROM lmn_surgery s
	WHERE s.cure_no = TRIM(p_cure_no)
		AND s.scheduled_time IS NOT NULL
		AND s.status <> 2;

	-- 入院锚点分页：第1页起点=入院日，之后每页 +7 天
	IF v_admit IS NULL THEN
		SET v_start = p_start_date;
	ELSEIF p_start_date < v_admit THEN
		SET v_start = v_admit;
	ELSE
		SET v_start = DATE_ADD(v_admit, INTERVAL (FLOOR(DATEDIFF(p_start_date, v_admit) / 7) * 7) DAY);
	END IF;
	SET v_end = DATE_ADD(v_start, INTERVAL 7 DAY);

	-- 1) header
	SELECT
		IFNULL(v_hosp_name, '') AS hospital_name,
		CONVERT(UNHEX('E4BD93E6B8A9E58D95') USING utf8mb4) AS title,
		IFNULL(p.name, '') AS patient_name,
		IFNULL(p.age_text, '') AS age_text,
		IFNULL(p.sex, '') AS gender,
		IFNULL(v.ward_name, '') AS ward_name,
		IFNULL(v.bed_no, '') AS bed_no,
		IFNULL(NULLIF(TRIM(p.medical_record_no), ''), v.cure_no) AS inpatient_no,
		v_start AS start_date,
		v_admit AS admit_date,
		v_surgery AS surgery_date
	FROM lmn_visit v
	INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
	WHERE v.cure_no = TRIM(p_cure_no)
	LIMIT 1;

	-- 2) days：按 item code 透视当日底栏；固定 7 行 day_index
	WITH RECURSIVE dates AS (
		SELECT v_start AS d, 0 AS n
		UNION ALL
		SELECT DATE_ADD(d, INTERVAL 1 DAY), n + 1 FROM dates WHERE n < 6
	),
	-- 日项目：仅启用配置；按 chart_key（空则用 code）填底栏槽
	day_items AS (
		SELECT
			DATE(r.record_time) AS d,
			LOWER(
				COALESCE(
					NULLIF(TRIM(cfg.chart_key), ''),
					i.item_code
				)
			) AS chart_key,
			i.value,
			i.value1,
			i.id,
			ROW_NUMBER() OVER (
				PARTITION BY DATE(r.record_time), LOWER(i.item_code)
				ORDER BY i.create_time DESC, i.id DESC
			) AS rn
		FROM lmn_vital_item i
		INNER JOIN lmn_vital_record r ON r.group_id = i.group_id
		INNER JOIN lmn_vital_day_item cfg
			ON LOWER(cfg.code) = LOWER(i.item_code) AND cfg.enabled = 1
		WHERE r.cure_no = TRIM(p_cure_no)
			AND r.record_kind = 'DAY'
			AND r.record_time >= v_start
			AND r.record_time < v_end
	),
	day_pivot AS (
		SELECT
			d,
			MAX(CASE WHEN chart_key = 'stool' THEN value END) AS stool,
			MAX(CASE WHEN chart_key = 'urine' THEN value END) AS urine_volume_ml,
			MAX(CASE WHEN chart_key = 'weight' THEN value END) AS weight_kg,
			MAX(CASE WHEN chart_key = 'weight' THEN value1 END) AS weight_note,
			MAX(CASE WHEN chart_key = 'height' THEN value END) AS height_cm,
			CAST(NULL AS CHAR) AS abdominal_cm,
			MAX(CASE WHEN chart_key = 'intake' THEN value END) AS intake_ml,
			MAX(CASE WHEN chart_key = 'output' THEN value END) AS output_ml,
			MAX(CASE WHEN chart_key = 'drainage' THEN value END) AS drainage_ml,
			MAX(CASE WHEN chart_key = 'allergy' THEN value END) AS allergy_drugs
		FROM day_items
		WHERE rn = 1
		GROUP BY d
	)
	SELECT
		dates.n AS day_index,
		dates.d AS `date`,
		CASE
			WHEN v_admit IS NULL THEN NULL
			WHEN DATEDIFF(dates.d, v_admit) + 1 > 0 THEN DATEDIFF(dates.d, v_admit) + 1
			ELSE NULL
		END AS hospital_day,
		CASE
			WHEN v_surgery IS NULL THEN NULL
			WHEN DATEDIFF(dates.d, v_surgery) >= 0 THEN DATEDIFF(dates.d, v_surgery)
			ELSE NULL
		END AS post_op_day,
		dp.stool AS stool,
		CAST(dp.urine_volume_ml AS DECIMAL(12, 2)) AS urine_volume_ml,
		CAST(dp.weight_kg AS DECIMAL(12, 2)) AS weight_kg,
		dp.weight_note AS weight_note,
		CAST(dp.height_cm AS DECIMAL(12, 2)) AS height_cm,
		CAST(dp.abdominal_cm AS DECIMAL(12, 2)) AS abdominal_cm,
		CAST(dp.intake_ml AS DECIMAL(12, 2)) AS intake_ml,
		CAST(dp.output_ml AS DECIMAL(12, 2)) AS output_ml,
		CAST(dp.drainage_ml AS DECIMAL(12, 2)) AS drainage_ml,
		dp.allergy_drugs AS allergy_drugs
	FROM dates
	LEFT JOIN day_pivot dp ON dp.d = dates.d
	ORDER BY dates.n;

	-- 3) slots：按天 × 时点；同 (day_index, slot) 可多组
	WITH RECURSIVE dates AS (
		SELECT v_start AS d, 0 AS n
		UNION ALL
		SELECT DATE_ADD(d, INTERVAL 1 DAY), n + 1 FROM dates WHERE n < 6
	),
	slot_hours AS (
		SELECT 2 AS h, 0 AS s UNION ALL SELECT 6, 1 UNION ALL SELECT 10, 2
		UNION ALL SELECT 14, 3 UNION ALL SELECT 18, 4 UNION ALL SELECT 22, 5
	),
	grid AS (
		SELECT dates.d, dates.n AS day_index, slot_hours.h, slot_hours.s AS slot_index
		FROM dates CROSS JOIN slot_hours
	),
	-- 归桶：格子标签 2/6/10/14/18/22 是 [00,04)/[04,08)…/[20,24) 的中心，
	-- 即 slot_index = FLOOR(HOUR / 4)，全部落当天，不再跨午夜归前一日。
	bucketed AS (
		SELECT
			DATE(r.record_time) AS d,
			CAST(2 + 4 * FLOOR(HOUR(r.record_time) / 4) AS SIGNED) AS h,
			r.group_id AS group_id,
			LOWER(i.item_code) AS code,
			i.value,
			i.value1,
			i.value2,
			r.record_time,
			i.create_time,
			i.id
		FROM lmn_vital_item i
		INNER JOIN lmn_vital_record r ON r.group_id = i.group_id
		WHERE r.cure_no = TRIM(p_cure_no)
			AND r.record_kind = 'SLOT'
			AND r.record_time >= v_start
			AND r.record_time < v_end
			AND LOWER(i.item_code) IN ('temp', 'pulse', 'hr', 'resp', 'bp', 'pain', 'spo2', 'status')
	),
	-- 只保留落在本周 7 天内的桶（跨午夜可能落到上周末）
	in_week AS (
		SELECT b.*
		FROM bucketed b
		INNER JOIN dates ON dates.d = b.d
	),
	-- 按组聚合；同格多组时由外层 create_time 排序体现
	agg AS (
		SELECT
			d,
			h,
			group_id,
			MAX(record_time) AS record_time,
			MAX(create_time) AS create_time,
			MAX(id) AS id,
			IFNULL(MAX(CASE WHEN code = 'status' THEN NULLIF(TRIM(value), '') END), 'none') AS status,
			MAX(CASE WHEN code = 'temp' THEN value END) AS temperature,
			MAX(CASE WHEN code = 'temp' THEN value1 END) AS temperature2,
			MAX(CASE WHEN code = 'temp' THEN value2 END) AS temp_route,
			MAX(CASE WHEN code = 'pulse' THEN CAST(value AS SIGNED) END) AS pulse,
			MAX(CASE WHEN code = 'resp' THEN CAST(value AS SIGNED) END) AS respiration,
			MAX(CASE WHEN code = 'hr' THEN CAST(value AS SIGNED) END) AS heart_rate,
			MAX(CASE WHEN code = 'pain' THEN CAST(value AS DECIMAL(12, 2)) END) AS pain_score,
			MAX(CASE WHEN code = 'pain' THEN CAST(value1 AS DECIMAL(12, 2)) END) AS pain_score_after,
			MAX(CASE WHEN code = 'bp' THEN CAST(value AS SIGNED) END) AS sbp,
			MAX(CASE WHEN code = 'bp' THEN CAST(value1 AS SIGNED) END) AS dbp,
			MAX(CASE WHEN code = 'spo2' THEN CAST(value AS SIGNED) END) AS spo2
		FROM in_week
		GROUP BY d, h, group_id
	)
	SELECT
		grid.day_index AS day_index,
		grid.slot_index AS slot_index,
		grid.d AS `date`,
		grid.h AS `hour`,
		agg.group_id AS group_id,
		agg.record_time AS record_time,
		agg.create_time AS create_time,
		IFNULL(agg.status, 'none') AS status,
		CAST(agg.temperature AS DECIMAL(12, 2)) AS temperature,
		CAST(agg.temperature2 AS DECIMAL(12, 2)) AS temperature2,
		agg.temp_route AS temp_route,
		agg.pulse AS pulse,
		agg.respiration AS respiration,
		agg.heart_rate AS heart_rate,
		agg.pain_score AS pain_score,
		agg.pain_score_after AS pain_score_after,
		agg.sbp AS sbp,
		agg.dbp AS dbp,
		agg.spo2 AS spo2
	FROM grid
	LEFT JOIN agg ON agg.d = grid.d AND agg.h = grid.h
	ORDER BY grid.day_index, grid.slot_index, agg.create_time DESC, agg.id DESC;

	-- 4) events：入院事件 + 手工 event 项
	SELECT
		DATEDIFF(DATE(v_admit_dt), v_start) AS day_index,
		CAST(FLOOR(HOUR(v_admit_dt) / 4) AS SIGNED) AS slot_index,
		DATE(v_admit_dt) AS `date`,
		HOUR(v_admit_dt) AS `hour`,
		v_admit_dt AS record_time,
		CONVERT(UNHEX('E585A5E999A2') USING utf8mb4) COLLATE utf8mb4_unicode_ci AS text
	WHERE v_admit_dt IS NOT NULL
		AND DATE(v_admit_dt) >= v_start
		AND DATE(v_admit_dt) < v_end
	UNION ALL
	SELECT
		DATEDIFF(DATE(r.record_time), v_start) AS day_index,
		CAST(FLOOR(HOUR(r.record_time) / 4) AS SIGNED) AS slot_index,
		DATE(r.record_time) AS `date`,
		HOUR(r.record_time) AS `hour`,
		r.record_time AS record_time,
		CAST(TRIM(i.value) AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci AS text
	FROM lmn_vital_item i
	INNER JOIN lmn_vital_record r ON r.group_id = i.group_id
	WHERE r.cure_no = TRIM(p_cure_no)
		AND r.record_kind = 'SLOT'
		AND r.record_time >= v_start
		AND r.record_time < v_end
		AND LOWER(i.item_code) = 'event'
		AND i.value IS NOT NULL
		AND TRIM(i.value) != '';
END;
