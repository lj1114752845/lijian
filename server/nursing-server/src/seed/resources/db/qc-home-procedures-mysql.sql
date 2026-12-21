-- =============================================================================
-- 质控首页看板统计过程（MySQL / OceanBase）
-- 本文件不要写 DELIMITER；由 installQcHomeProcedures / installAllProcedures 安装。
-- 禁止写 DEFINER / SQL SECURITY。
-- 前缀：usp_qc_home_*
-- p_ward_code：空=全院；非空=精确匹配 ward_code
-- =============================================================================

DROP PROCEDURE IF EXISTS usp_qc_home_adverse_trend;
DROP PROCEDURE IF EXISTS usp_qc_home_check_progress;
DROP PROCEDURE IF EXISTS usp_qc_home_kpi_alert;
DROP PROCEDURE IF EXISTS usp_qc_home_risk_watch;
DROP PROCEDURE IF EXISTS usp_qc_home_query;
DROP PROCEDURE IF EXISTS usp_qc_home_adverse_ward;
DROP PROCEDURE IF EXISTS usp_qc_home_risk_ward;
DROP PROCEDURE IF EXISTS usp_qc_home_check_pass_rate;
DROP PROCEDURE IF EXISTS usp_qc_home_summary;

-- -----------------------------------------------------------------------------
-- usp_qc_home_adverse_trend — 自由区间新发 / 闭环
-- 入参：p_start_date、p_end_date（YYYY-MM-DD；非法/空则近 7 日）、p_ward_code（空=全院）
-- 列：day_key(YYYY-MM-DD), new_cnt, closed_cnt
-- 新发：occurred_at 落日且 status 非 DRAFT/RETURNED；闭环：closed_at 落日且 status=CLOSED
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_adverse_trend(
	IN p_start_date VARCHAR(32),
	IN p_end_date VARCHAR(32),
	IN p_ward_code VARCHAR(64)
)
BEGIN
	DECLARE v_start DATE;
	DECLARE v_end DATE;

	SET v_start = STR_TO_DATE(NULLIF(TRIM(p_start_date), ''), '%Y-%m-%d');
	SET v_end = STR_TO_DATE(NULLIF(TRIM(p_end_date), ''), '%Y-%m-%d');
	IF v_end IS NULL THEN
		SET v_end = CURDATE();
	END IF;
	IF v_start IS NULL THEN
		SET v_start = DATE_SUB(v_end, INTERVAL 6 DAY);
	END IF;
	IF v_start > v_end THEN
		SET v_start = v_end;
	END IF;
	IF DATEDIFF(v_end, v_start) > 89 THEN
		SET v_start = DATE_SUB(v_end, INTERVAL 89 DAY);
	END IF;

	WITH RECURSIVE days AS (
		SELECT v_start AS d
		UNION ALL
		SELECT DATE_ADD(d, INTERVAL 1 DAY) FROM days WHERE d < v_end
	),
	new_agg AS (
		SELECT DATE(e.occurred_at) AS d, COUNT(1) AS cnt
		FROM lmn_qc_adverse_event e
		WHERE e.status NOT IN ('DRAFT', 'RETURNED')
			AND e.occurred_at >= v_start
			AND e.occurred_at < DATE_ADD(v_end, INTERVAL 1 DAY)
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR e.ward_code = TRIM(p_ward_code))
		GROUP BY DATE(e.occurred_at)
	),
	closed_agg AS (
		SELECT DATE(e.closed_at) AS d, COUNT(1) AS cnt
		FROM lmn_qc_adverse_event e
		WHERE e.status = 'CLOSED'
			AND e.closed_at IS NOT NULL
			AND e.closed_at >= v_start
			AND e.closed_at < DATE_ADD(v_end, INTERVAL 1 DAY)
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR e.ward_code = TRIM(p_ward_code))
		GROUP BY DATE(e.closed_at)
	)
	SELECT
		DATE_FORMAT(days.d, '%Y-%m-%d') AS day_key,
		IFNULL(new_agg.cnt, 0) AS new_cnt,
		IFNULL(closed_agg.cnt, 0) AS closed_cnt
	FROM days
	LEFT JOIN new_agg ON new_agg.d = days.d
	LEFT JOIN closed_agg ON closed_agg.d = days.d
	ORDER BY days.d;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_check_progress — 检查计划状态分布（不含 CANCELLED）
-- 列：item_code, item_name, cnt
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_check_progress(IN p_ward_code VARCHAR(64))
BEGIN
	SELECT
		p.status AS item_code,
		CASE p.status
			WHEN 'PLANNED' THEN '未开始'
			WHEN 'IN_PROGRESS' THEN '进行中'
			WHEN 'DONE' THEN '已完成'
			WHEN 'IMPROVING' THEN '整改中'
			WHEN 'CLOSED' THEN '已关闭'
			ELSE p.status
		END AS item_name,
		COUNT(1) AS cnt
	FROM lmn_qc_check_plan p
	WHERE p.status <> 'CANCELLED'
		AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR p.ward_code = TRIM(p_ward_code))
	GROUP BY p.status
	ORDER BY FIELD(p.status, 'PLANNED', 'IN_PROGRESS', 'DONE', 'IMPROVING', 'CLOSED'), p.status;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_kpi_alert — 最近已确认「月度」周期中的超标指标
-- 列：item_code, item_name, metric_value（超标病区数；单病区时用 rate）
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_kpi_alert(IN p_ward_code VARCHAR(64))
BEGIN
	DECLARE v_key VARCHAR(16) DEFAULT NULL;
	DECLARE v_single TINYINT DEFAULT 0;

	IF p_ward_code IS NOT NULL AND TRIM(p_ward_code) <> '' THEN
		SET v_single = 1;
	END IF;

	SELECT p.period_key INTO v_key
	FROM lmn_qc_kpi_period p
	WHERE p.status = 'CONFIRMED'
		AND p.period_type = 'MONTH'
		AND (v_single = 0 OR p.ward_code = TRIM(p_ward_code))
	ORDER BY p.range_from DESC
	LIMIT 1;

	IF v_key IS NULL THEN
		SELECT
			CAST(NULL AS CHAR) AS item_code,
			CAST(NULL AS CHAR) AS item_name,
			CAST(NULL AS DECIMAL(18, 4)) AS metric_value
		WHERE 1 = 0;
	ELSEIF v_single = 1 THEN
		SELECT
			v.indicator_code AS item_code,
			IFNULL(NULLIF(TRIM(v.indicator_name), ''), v.indicator_code) AS item_name,
			IFNULL(v.rate, 0) AS metric_value
		FROM lmn_qc_kpi_period p
		INNER JOIN lmn_qc_kpi_value v ON v.period_id = p.id
		WHERE p.status = 'CONFIRMED'
			AND p.period_type = 'MONTH'
			AND p.period_key = v_key
			AND p.ward_code = TRIM(p_ward_code)
			AND v.alert = 1
		ORDER BY v.indicator_code;
	ELSE
		SELECT
			v.indicator_code AS item_code,
			MAX(IFNULL(NULLIF(TRIM(v.indicator_name), ''), v.indicator_code)) AS item_name,
			COUNT(1) AS metric_value
		FROM lmn_qc_kpi_period p
		INNER JOIN lmn_qc_kpi_value v ON v.period_id = p.id
		WHERE p.status = 'CONFIRMED'
			AND p.period_type = 'MONTH'
			AND p.period_key = v_key
			AND v.alert = 1
		GROUP BY v.indicator_code
		ORDER BY metric_value DESC, v.indicator_code;
	END IF;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_risk_watch — 在监高危按风险码
-- 列：item_code, item_name, cnt
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_risk_watch(IN p_ward_code VARCHAR(64))
BEGIN
	SELECT
		c.risk_code AS item_code,
		IFNULL(
			(
				SELECT m.name
				FROM lmn_sys_metadata m
				WHERE m.category = 'RISK_TAG'
					AND m.code = c.risk_code
					AND m.enabled = 1
				LIMIT 1
			),
			c.risk_code
		) AS item_name,
		COUNT(1) AS cnt
	FROM lmn_qc_risk_case c
	WHERE c.status = 'ACTIVE'
		AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR c.ward_code = TRIM(p_ward_code))
	GROUP BY c.risk_code
	ORDER BY cnt DESC, c.risk_code;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_query — 查询面板按病区汇总
-- p_dim：adverse / check / kpi / risk
-- 列：item_code(ward), item_name, cnt
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_query(
	IN p_dim VARCHAR(32),
	IN p_from DATETIME,
	IN p_to DATETIME,
	IN p_ward_code VARCHAR(64)
)
BEGIN
	DECLARE v_dim VARCHAR(32) DEFAULT 'adverse';
	DECLARE v_from DATETIME;
	DECLARE v_to DATETIME;

	SET v_dim = LOWER(TRIM(IFNULL(p_dim, 'adverse')));
	SET v_from = IFNULL(p_from, DATE_SUB(CURDATE(), INTERVAL 30 DAY));
	SET v_to = IFNULL(p_to, DATE_ADD(CURDATE(), INTERVAL 1 DAY));

	IF v_dim = 'check' THEN
		SELECT
			IFNULL(NULLIF(TRIM(p.ward_code), ''), '(未填病区)') AS item_code,
			IFNULL(
				(
					SELECT d.name FROM lmn_sys_dept d
					WHERE UPPER(d.type) = 'WARD' AND d.enabled = 1
						AND (d.code = p.ward_code OR d.his_code = p.ward_code)
					LIMIT 1
				),
				IFNULL(NULLIF(TRIM(p.ward_code), ''), '(未填病区)')
			) AS item_name,
			COUNT(1) AS cnt
		FROM lmn_qc_check_plan p
		WHERE p.status <> 'CANCELLED'
			AND p.planned_date >= DATE(v_from)
			AND p.planned_date < DATE(v_to)
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR p.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(p.ward_code), ''), '(未填病区)')
		ORDER BY cnt DESC;
	ELSEIF v_dim = 'risk' THEN
		SELECT
			IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)') AS item_code,
			IFNULL(
				(
					SELECT d.name FROM lmn_sys_dept d
					WHERE UPPER(d.type) = 'WARD' AND d.enabled = 1
						AND (d.code = c.ward_code OR d.his_code = c.ward_code)
					LIMIT 1
				),
				IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)')
			) AS item_name,
			COUNT(1) AS cnt
		FROM lmn_qc_risk_case c
		WHERE c.status = 'ACTIVE'
			AND c.enrolled_at >= v_from
			AND c.enrolled_at < v_to
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR c.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)')
		ORDER BY cnt DESC;
	ELSEIF v_dim = 'kpi' THEN
		SELECT
			IFNULL(NULLIF(TRIM(per.ward_code), ''), '(未填病区)') AS item_code,
			IFNULL(
				(
					SELECT d.name FROM lmn_sys_dept d
					WHERE UPPER(d.type) = 'WARD' AND d.enabled = 1
						AND (d.code = per.ward_code OR d.his_code = per.ward_code)
					LIMIT 1
				),
				IFNULL(NULLIF(TRIM(per.ward_code), ''), '(未填病区)')
			) AS item_name,
			SUM(CASE WHEN v.alert = 1 THEN 1 ELSE 0 END) AS cnt
		FROM lmn_qc_kpi_period per
		INNER JOIN lmn_qc_kpi_value v ON v.period_id = per.id
		WHERE per.status = 'CONFIRMED'
			AND per.period_type = 'MONTH'
			AND per.period_key >= DATE_FORMAT(v_from, '%Y-%m')
			AND per.period_key <= DATE_FORMAT(DATE_SUB(v_to, INTERVAL 1 SECOND), '%Y-%m')
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR per.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(per.ward_code), ''), '(未填病区)')
		ORDER BY cnt DESC;
	ELSE
		-- adverse（默认）
		SELECT
			IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)') AS item_code,
			IFNULL(
				(
					SELECT d.name FROM lmn_sys_dept d
					WHERE UPPER(d.type) = 'WARD' AND d.enabled = 1
						AND (d.code = e.ward_code OR d.his_code = e.ward_code)
					LIMIT 1
				),
				IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)')
			) AS item_name,
			COUNT(1) AS cnt
		FROM lmn_qc_adverse_event e
		WHERE e.status NOT IN ('DRAFT', 'RETURNED')
			AND e.occurred_at >= v_from
			AND e.occurred_at < v_to
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR e.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)')
		ORDER BY cnt DESC;
	END IF;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_adverse_ward — 自由区间不良事件按病区发生占比
-- 入参：p_start_date、p_end_date（YYYY-MM-DD；非法/空则近 30 日）、p_ward_code（空=全院）
-- 列：item_code(ward), item_name, cnt
-- 口径：status 非 DRAFT/RETURNED，occurred_at 落窗
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_adverse_ward(
	IN p_start_date VARCHAR(32),
	IN p_end_date VARCHAR(32),
	IN p_ward_code VARCHAR(64)
)
BEGIN
	DECLARE v_start DATE;
	DECLARE v_end DATE;

	SET v_start = STR_TO_DATE(NULLIF(TRIM(p_start_date), ''), '%Y-%m-%d');
	SET v_end = STR_TO_DATE(NULLIF(TRIM(p_end_date), ''), '%Y-%m-%d');
	IF v_end IS NULL THEN
		SET v_end = CURDATE();
	END IF;
	IF v_start IS NULL THEN
		SET v_start = DATE_SUB(v_end, INTERVAL 29 DAY);
	END IF;
	IF v_start > v_end THEN
		SET v_start = v_end;
	END IF;
	IF DATEDIFF(v_end, v_start) > 364 THEN
		SET v_start = DATE_SUB(v_end, INTERVAL 364 DAY);
	END IF;

	SELECT
		IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)') AS item_code,
		IFNULL(
			(
				SELECT d.name FROM lmn_sys_dept d
				WHERE UPPER(d.type) = 'WARD' AND d.enabled = 1
					AND (d.code = e.ward_code OR d.his_code = e.ward_code)
				LIMIT 1
			),
			IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)')
		) AS item_name,
		COUNT(1) AS cnt
	FROM lmn_qc_adverse_event e
	WHERE e.status NOT IN ('DRAFT', 'RETURNED')
		AND e.occurred_at >= v_start
		AND e.occurred_at < DATE_ADD(v_end, INTERVAL 1 DAY)
		AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR e.ward_code = TRIM(p_ward_code))
	GROUP BY IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)')
	ORDER BY cnt DESC;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_risk_ward — 在监高危按病区占比
-- 列：item_code(ward), item_name, cnt
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_risk_ward(IN p_ward_code VARCHAR(64))
BEGIN
	SELECT
		IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)') AS item_code,
		IFNULL(
			(
				SELECT d.name FROM lmn_sys_dept d
				WHERE UPPER(d.type) = 'WARD' AND d.enabled = 1
					AND (d.code = c.ward_code OR d.his_code = c.ward_code)
				LIMIT 1
			),
			IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)')
		) AS item_name,
		COUNT(1) AS cnt
	FROM lmn_qc_risk_case c
	WHERE c.status = 'ACTIVE'
		AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR c.ward_code = TRIM(p_ward_code))
	GROUP BY IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)')
	ORDER BY cnt DESC;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_check_pass_rate — 质控检查总合格率（条目 PASS/FAIL）
-- 列：pass_cnt, fail_cnt, pass_rate（0–100；无计分条目时为 NULL）
-- 口径：已提交记录上的打分结果；不含 NA/空
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_check_pass_rate(IN p_ward_code VARCHAR(64))
BEGIN
	DECLARE v_pass INT DEFAULT 0;
	DECLARE v_fail INT DEFAULT 0;

	SELECT
		IFNULL(SUM(CASE WHEN s.result = 'PASS' THEN 1 ELSE 0 END), 0),
		IFNULL(SUM(CASE WHEN s.result = 'FAIL' THEN 1 ELSE 0 END), 0)
	INTO v_pass, v_fail
	FROM lmn_qc_check_score s
	INNER JOIN lmn_qc_check_record r ON r.id = s.record_id
	INNER JOIN lmn_qc_check_plan p ON p.id = r.plan_id
	WHERE r.status = 'SUBMITTED'
		AND p.status <> 'CANCELLED'
		AND s.result IN ('PASS', 'FAIL')
		AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR p.ward_code = TRIM(p_ward_code));

	SELECT
		v_pass AS pass_cnt,
		v_fail AS fail_cnt,
		CASE
			WHEN (v_pass + v_fail) = 0 THEN NULL
			ELSE ROUND(v_pass * 100.0 / (v_pass + v_fail), 2)
		END AS pass_rate;
END;

-- -----------------------------------------------------------------------------
-- usp_qc_home_summary — 质控汇总（按病区）
-- 入参：起止日 YYYY-MM-DD（空=近 7 日）、病区（空=全院）
-- 列：ward_code, ward_name,
--     adverse_cnt（区间新发）, adverse_open_cnt（区间内未闭环）,
--     check_cnt（区间计划）, check_open_cnt（未完成计划）,
--     risk_active_cnt（当前在监）, kpi_alert_cnt（区间涉及月份已确认超标）
-- -----------------------------------------------------------------------------
CREATE PROCEDURE usp_qc_home_summary(
	IN p_start_date VARCHAR(32),
	IN p_end_date VARCHAR(32),
	IN p_ward_code VARCHAR(64)
)
BEGIN
	DECLARE v_start DATE;
	DECLARE v_end DATE;
	DECLARE v_ym_from CHAR(7);
	DECLARE v_ym_to CHAR(7);

	SET v_start = STR_TO_DATE(NULLIF(TRIM(p_start_date), ''), '%Y-%m-%d');
	SET v_end = STR_TO_DATE(NULLIF(TRIM(p_end_date), ''), '%Y-%m-%d');
	IF v_end IS NULL THEN
		SET v_end = CURDATE();
	END IF;
	IF v_start IS NULL THEN
		SET v_start = DATE_SUB(v_end, INTERVAL 6 DAY);
	END IF;
	IF v_start > v_end THEN
		SET v_start = v_end;
	END IF;
	IF DATEDIFF(v_end, v_start) > 89 THEN
		SET v_start = DATE_SUB(v_end, INTERVAL 89 DAY);
	END IF;
	SET v_ym_from = DATE_FORMAT(v_start, '%Y-%m');
	SET v_ym_to = DATE_FORMAT(v_end, '%Y-%m');

	WITH
	adverse_agg AS (
		SELECT
			IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)') AS ward_code,
			COUNT(1) AS adverse_cnt,
			SUM(CASE WHEN e.status <> 'CLOSED' THEN 1 ELSE 0 END) AS adverse_open_cnt
		FROM lmn_qc_adverse_event e
		WHERE e.status NOT IN ('DRAFT', 'RETURNED')
			AND e.occurred_at >= v_start
			AND e.occurred_at < DATE_ADD(v_end, INTERVAL 1 DAY)
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR e.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(e.ward_code), ''), '(未填病区)')
	),
	check_agg AS (
		SELECT
			IFNULL(NULLIF(TRIM(p.ward_code), ''), '(未填病区)') AS ward_code,
			COUNT(1) AS check_cnt,
			SUM(CASE WHEN p.status NOT IN ('DONE', 'CLOSED', 'CANCELLED') THEN 1 ELSE 0 END) AS check_open_cnt
		FROM lmn_qc_check_plan p
		WHERE p.status <> 'CANCELLED'
			AND p.planned_date >= v_start
			AND p.planned_date <= v_end
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR p.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(p.ward_code), ''), '(未填病区)')
	),
	risk_agg AS (
		SELECT
			IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)') AS ward_code,
			COUNT(1) AS risk_active_cnt
		FROM lmn_qc_risk_case c
		WHERE c.status = 'ACTIVE'
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR c.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(c.ward_code), ''), '(未填病区)')
	),
	kpi_agg AS (
		SELECT
			IFNULL(NULLIF(TRIM(per.ward_code), ''), '(未填病区)') AS ward_code,
			SUM(CASE WHEN v.alert = 1 THEN 1 ELSE 0 END) AS kpi_alert_cnt
		FROM lmn_qc_kpi_period per
		INNER JOIN lmn_qc_kpi_value v ON v.period_id = per.id
		WHERE per.status = 'CONFIRMED'
			AND per.period_type = 'MONTH'
			AND per.period_key >= v_ym_from
			AND per.period_key <= v_ym_to
			AND (p_ward_code IS NULL OR TRIM(p_ward_code) = '' OR per.ward_code = TRIM(p_ward_code))
		GROUP BY IFNULL(NULLIF(TRIM(per.ward_code), ''), '(未填病区)')
	),
	ward_keys AS (
		SELECT ward_code FROM adverse_agg
		UNION
		SELECT ward_code FROM check_agg
		UNION
		SELECT ward_code FROM risk_agg
		UNION
		SELECT ward_code FROM kpi_agg
	)
	SELECT
		wk.ward_code,
		IFNULL(
			(
				SELECT d.name FROM lmn_sys_dept d
				WHERE UPPER(d.type) = 'WARD' AND d.enabled = 1
					AND (d.code = wk.ward_code OR d.his_code = wk.ward_code)
				LIMIT 1
			),
			wk.ward_code
		) AS ward_name,
		IFNULL(a.adverse_cnt, 0) AS adverse_cnt,
		IFNULL(a.adverse_open_cnt, 0) AS adverse_open_cnt,
		IFNULL(c.check_cnt, 0) AS check_cnt,
		IFNULL(c.check_open_cnt, 0) AS check_open_cnt,
		IFNULL(r.risk_active_cnt, 0) AS risk_active_cnt,
		IFNULL(k.kpi_alert_cnt, 0) AS kpi_alert_cnt
	FROM ward_keys wk
	LEFT JOIN adverse_agg a ON a.ward_code = wk.ward_code
	LEFT JOIN check_agg c ON c.ward_code = wk.ward_code
	LEFT JOIN risk_agg r ON r.ward_code = wk.ward_code
	LEFT JOIN kpi_agg k ON k.ward_code = wk.ward_code
	ORDER BY adverse_cnt DESC, check_cnt DESC, risk_active_cnt DESC, ward_name;
END;
