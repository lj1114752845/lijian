-- =============================================================================
-- 质量指标核算过程（MySQL）
-- 本文件不要写 DELIMITER；由 createSheetTables / installAllProcedures / installQcKpiProcedures 安装。
-- 禁止写 DEFINER / SQL SECURITY。
--
-- 契约：CALL usp_qc_kpi_calc(ward, time_from, time_to)
--   时间半开区间 [time_from, time_to)，日历日按 Asia/Shanghai（会话时区 → +08:00）
--   结果集一行一指标：
--     indicator_code VARCHAR  与 lmn_qc_kpi_indicator.code 对齐
--     numerator      DECIMAL   分子
--     denominator    DECIMAL   分母（COUNT 类可为 1）
--   率值 / 告警由服务端按指标配置的倍率与目标计算；改口径改本过程后重新安装即可。
-- =============================================================================

DROP PROCEDURE IF EXISTS usp_qc_kpi_facts;
DROP PROCEDURE IF EXISTS usp_qc_kpi_calc;

CREATE PROCEDURE usp_qc_kpi_calc(
	IN p_ward_code VARCHAR(64),
	IN p_time_from DATETIME,
	IN p_time_to DATETIME
)
BEGIN
	DECLARE v_ward VARCHAR(64);
	DECLARE v_start_d DATE;
	DECLARE v_end_excl_d DATE;
	DECLARE v_last_d DATE;
	DECLARE v_bed_days DECIMAL(14,4) DEFAULT 0;
	DECLARE v_period_patients DECIMAL(14,4) DEFAULT 0;
	DECLARE v_fall DECIMAL(14,4) DEFAULT 0;
	DECLARE v_pressure DECIMAL(14,4) DEFAULT 0;
	DECLARE v_unplanned DECIMAL(14,4) DEFAULT 0;
	DECLARE v_ae_total DECIMAL(14,4) DEFAULT 0;
	DECLARE v_restraint_days DECIMAL(14,4) DEFAULT 0;
	DECLARE v_catheter_days DECIMAL(14,4) DEFAULT 0;

	SET v_ward = TRIM(IFNULL(p_ward_code, ''));
	IF v_ward = '' OR p_time_from IS NULL OR p_time_to IS NULL OR p_time_to <= p_time_from THEN
		SELECT 'NQI_07A' AS indicator_code, 0 AS numerator, 0 AS denominator
		UNION ALL SELECT 'NQI_08', 0, 0
		UNION ALL SELECT 'NQI_06', 0, 0
		UNION ALL SELECT 'NQI_09', 0, 0
		UNION ALL SELECT 'NQI_AE', 0, 1;
	ELSE
		SET v_start_d = DATE(CONVERT_TZ(p_time_from, @@session.time_zone, '+08:00'));
		SET v_end_excl_d = DATE(CONVERT_TZ(p_time_to, @@session.time_zone, '+08:00'));
		SET v_last_d = DATE_SUB(v_end_excl_d, INTERVAL 1 DAY);

		SELECT COALESCE(SUM(
			GREATEST(
				0,
				DATEDIFF(
					LEAST(
						COALESCE(
							DATE(CONVERT_TZ(v.out_time, @@session.time_zone, '+08:00')),
							v_last_d
						),
						v_last_d
					),
					GREATEST(
						DATE(CONVERT_TZ(COALESCE(v.in_time, v.ward_in_time, v.create_time), @@session.time_zone, '+08:00')),
						v_start_d
					)
				) + 1
			)
		), 0) INTO v_bed_days
		FROM lmn_visit v
		WHERE UPPER(TRIM(v.ward_code)) = UPPER(v_ward)
			AND DATE(CONVERT_TZ(COALESCE(v.in_time, v.ward_in_time, v.create_time), @@session.time_zone, '+08:00')) < v_end_excl_d
			AND COALESCE(
				DATE(CONVERT_TZ(v.out_time, @@session.time_zone, '+08:00')),
				v_last_d
			) >= v_start_d;

		SELECT COUNT(1) INTO v_period_patients
		FROM lmn_visit v
		WHERE UPPER(TRIM(v.ward_code)) = UPPER(v_ward)
			AND (
				(
					DATE(CONVERT_TZ(COALESCE(v.in_time, v.ward_in_time, v.create_time), @@session.time_zone, '+08:00')) < v_start_d
					AND (
						v.out_time IS NULL
						OR DATE(CONVERT_TZ(v.out_time, @@session.time_zone, '+08:00')) >= v_start_d
					)
				)
				OR (
					DATE(CONVERT_TZ(COALESCE(v.in_time, v.ward_in_time, v.create_time), @@session.time_zone, '+08:00')) >= v_start_d
					AND DATE(CONVERT_TZ(COALESCE(v.in_time, v.ward_in_time, v.create_time), @@session.time_zone, '+08:00')) < v_end_excl_d
				)
			);

		SELECT COUNT(1) INTO v_fall
		FROM lmn_qc_adverse_event
		WHERE UPPER(TRIM(ward_code)) = UPPER(v_ward)
			AND occurrence_kind = 'HAPPENED'
			AND status NOT IN ('DRAFT', 'RETURNED')
			AND event_type = 'FALL'
			AND occurred_at >= p_time_from AND occurred_at < p_time_to;

		SELECT COUNT(1) INTO v_pressure
		FROM lmn_qc_adverse_event
		WHERE UPPER(TRIM(ward_code)) = UPPER(v_ward)
			AND occurrence_kind = 'HAPPENED'
			AND status NOT IN ('DRAFT', 'RETURNED')
			AND event_type = 'PRESSURE'
			AND occurred_at >= p_time_from AND occurred_at < p_time_to;

		SELECT COUNT(1) INTO v_unplanned
		FROM lmn_qc_adverse_event
		WHERE UPPER(TRIM(ward_code)) = UPPER(v_ward)
			AND occurrence_kind = 'HAPPENED'
			AND status NOT IN ('DRAFT', 'RETURNED')
			AND event_type = 'UNPLANNED_EXTUBATION'
			AND occurred_at >= p_time_from AND occurred_at < p_time_to;

		SELECT COUNT(1) INTO v_ae_total
		FROM lmn_qc_adverse_event
		WHERE UPPER(TRIM(ward_code)) = UPPER(v_ward)
			AND occurrence_kind = 'HAPPENED'
			AND status NOT IN ('DRAFT', 'RETURNED')
			AND occurred_at >= p_time_from AND occurred_at < p_time_to;

		SELECT COALESCE(SUM(
			GREATEST(
				0,
				DATEDIFF(
					LEAST(
						COALESCE(
							DATE(CONVERT_TZ(c.cleared_at, @@session.time_zone, '+08:00')),
							v_last_d
						),
						v_last_d
					),
					GREATEST(
						DATE(CONVERT_TZ(c.enrolled_at, @@session.time_zone, '+08:00')),
						v_start_d
					)
				) + 1
			)
		), 0) INTO v_restraint_days
		FROM lmn_qc_risk_case c
		WHERE UPPER(TRIM(c.ward_code)) = UPPER(v_ward)
			AND UPPER(c.risk_code) = 'RESTRAINT'
			AND c.status IN ('ACTIVE', 'CLEARED')
			AND DATE(CONVERT_TZ(c.enrolled_at, @@session.time_zone, '+08:00')) < v_end_excl_d
			AND COALESCE(
				DATE(CONVERT_TZ(c.cleared_at, @@session.time_zone, '+08:00')),
				v_last_d
			) >= v_start_d;

		-- 导管留置日（拔管率分母）：按患者取导管记录的覆盖区间，窗口内裁剪后求和。
		--   ① PIPE（导管风险）个案在册区间 —— 规则自动入册的中高危患者；
		--   ② RISK_TUBE 导管评估（已归档）的首次→末次评估日 —— 含低危、未入册患者。
		-- 只算 ① 时分子（全部非计划拔管事件）与分母（仅中高危）不是同一群人，率系统性偏高；
		-- 完全不做导管评估的病区仍为 0 → 服务端按 NO_DENOM 不出率，不编造数据。
		-- 同一患者多段带管按首末合并（演示口径）；接入真实置管/拔管时间后改区间并集。
		SELECT COALESCE(SUM(
			GREATEST(
				0,
				DATEDIFF(
					LEAST(s.d_to, v_last_d),
					GREATEST(s.d_from, v_start_d)
				) + 1
			)
		), 0) INTO v_catheter_days
		FROM (
			SELECT seg.cure_no,
				MIN(seg.d_from) AS d_from,
				MAX(seg.d_to) AS d_to
			FROM (
				SELECT c.cure_no,
					DATE(CONVERT_TZ(c.enrolled_at, @@session.time_zone, '+08:00')) AS d_from,
					COALESCE(
						DATE(CONVERT_TZ(c.cleared_at, @@session.time_zone, '+08:00')),
						v_last_d
					) AS d_to
				FROM lmn_qc_risk_case c
				WHERE UPPER(TRIM(c.ward_code)) = UPPER(v_ward)
					AND UPPER(c.risk_code) = 'PIPE'
					AND c.status IN ('ACTIVE', 'CLEARED')
				UNION ALL
				SELECT r.cure_no,
					MIN(DATE(CONVERT_TZ(COALESCE(r.record_time, r.submit_time, r.create_time), @@session.time_zone, '+08:00'))) AS d_from,
					MAX(DATE(CONVERT_TZ(COALESCE(r.record_time, r.submit_time, r.create_time), @@session.time_zone, '+08:00'))) AS d_to
				FROM lmn_sheet_record r
				JOIN lmn_visit v ON v.cure_no = r.cure_no
				WHERE r.sheet_code = 'RISK_TUBE'
					AND r.status = 2
					AND UPPER(TRIM(v.ward_code)) = UPPER(v_ward)
				GROUP BY r.cure_no
			) seg
			GROUP BY seg.cure_no
		) s;

		-- 一行一指标结果（率由服务端用 multiplier 换算）
		SELECT 'NQI_07A' AS indicator_code, v_fall AS numerator, v_bed_days AS denominator
		UNION ALL SELECT 'NQI_08', v_pressure, v_period_patients
		UNION ALL SELECT 'NQI_06', v_restraint_days, v_bed_days
		UNION ALL SELECT 'NQI_09', v_unplanned, v_catheter_days
		UNION ALL SELECT 'NQI_AE', v_ae_total, 1;
	END IF;
END;
