-- 大屏演示假数据过程（usp_fake_dash_*）。
-- 真实数据只保留床位卡：usp_bed_board_list / usp_bed_board_recent_out / usp_bed_visit_by_cure。
-- 原 usp_dash_* 真实过程已删除；下列 DROP 用于清理存量库。

DROP PROCEDURE IF EXISTS usp_dash_nurse_tasks;
DROP PROCEDURE IF EXISTS usp_dash_reminders;
DROP PROCEDURE IF EXISTS usp_dash_ward_dynamics;
DROP PROCEDURE IF EXISTS usp_dash_bed_duty;
DROP PROCEDURE IF EXISTS usp_dash_risk_beds;
DROP PROCEDURE IF EXISTS usp_dash_order_review;
DROP PROCEDURE IF EXISTS usp_dash_vital_alert;

DROP PROCEDURE IF EXISTS usp_fake_dash_today_surgery;
DROP PROCEDURE IF EXISTS usp_fake_dash_nurse_todo;
DROP PROCEDURE IF EXISTS usp_fake_dash_bedside_todo;
DROP PROCEDURE IF EXISTS usp_fake_dash_risk_stats;

-- 今日手术（假数据）
CREATE PROCEDURE usp_fake_dash_today_surgery(IN p_ward_keys TEXT)
BEGIN
	SELECT '01' AS BedNo, '张*' AS PatientName, '腹腔镜胆囊切除术' AS SurgeryName, '09:30' AS PlanTime, '待手术' AS Status
	UNION ALL SELECT '03', '李*', '骨折内固定取出术', '11:00', '术中'
	UNION ALL SELECT '08', '王*', '剖宫产术', '14:30', '待手术';
END;

-- 护理待办（假数据：类别 + 数量）
CREATE PROCEDURE usp_fake_dash_nurse_todo(IN p_ward_keys TEXT)
BEGIN
	SELECT '入院评估' AS TodoName, 3 AS Cnt
	UNION ALL SELECT '出院评估', 2
	UNION ALL SELECT '护理记录', 5
	UNION ALL SELECT '医嘱审核', 1;
END;

-- 床旁待办（假数据：类别 + 数量）
CREATE PROCEDURE usp_fake_dash_bedside_todo(IN p_ward_keys TEXT)
BEGIN
	SELECT '待执行输液' AS TodoName, 4 AS Cnt
	UNION ALL SELECT '待采血', 2
	UNION ALL SELECT '待皮试', 1
	UNION ALL SELECT '待发药', 6;
END;

-- 风险病人数统计（假数据：危重 / 病重 / 跌倒等）
CREATE PROCEDURE usp_fake_dash_risk_stats(IN p_ward_keys TEXT)
BEGIN
	SELECT '危重' AS RiskName, 2 AS Cnt
	UNION ALL SELECT '病重', 4
	UNION ALL SELECT '跌倒', 1
	UNION ALL SELECT '压力性损伤', 1
	UNION ALL SELECT '管路滑脱', 1;
END;
