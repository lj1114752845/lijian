-- 清空业务运行时数据。只删行，不删表、不改结构。
-- 执行前请确认当前库：SELECT DATABASE();
-- 整段在一个事务里。看完删除结果后再提交；想撤销就 ROLLBACK。
--
-- 对应 seed（推荐）：gradlew clearBusinessData
--   默认：清衍生业务 + 病人主数据 + 科室人员
--   保留病人列表与科室病区：gradlew clearBusinessDataKeepPatientOrg
--   （等价：NURSING_KEEP_PATIENT_ORG=1 再跑 clearBusinessData）
-- 本 SQL 为手工版，等价于「默认清全部」；要保留病人/组织请用 Gradle 任务。
--
-- =============================================================================
-- 会清空（衍生业务始终清；病人主数据/组织见上）
--   文书填写：lmn_sheet_record_detail、lmn_sheet_record
--   护理计划实例与任务：lmn_nurse_task、lmn_care_item、lmn_care_plan
--   手术台账：lmn_surgery（术前护理包由规则派生，随任务一起清）
--   体征/出入量：lmn_vital_item / lmn_vital_record
--   交班单：lmn_hand_patient、lmn_hand_shift
--   病人主数据：allergy / risk / visit_staff / visit / patient（不含医嘱/床旁等衍生）
--   医疗组：lmn_med_team_member、lmn_med_team
--   质控检查：lmn_qc_check_issue / score / record / plan（检查表模板保留）
--   质控不良事件：lmn_qc_adverse_action / rca / event
--   HIS 镜像与入站：his_*、lmn_his_inbound_log / lmn_his_outbound_log
--   上传登记：lmn_upload_resource
--   登录会话：lmn_sys_refresh_token
--
-- 不会动（配置）
--   元数据：lmn_sys_metadata
--   系统配置：lmn_sys_config
--   文书模板：lmn_sheet / item / item_option
--   UI 布局：lmn_ui_layout（含床卡等，按 layout_type）
--   护理计划配置：lmn_care_tpl / tpl_item / rule
--   交班配置：lmn_hand_shift_tpl / hand_patient_model / hand_patient_model_rule
-- 本 SQL 也不删科室/账号（与旧手工脚本一致）；Gradle 默认任务会删科室与非超管。
-- =============================================================================

START TRANSACTION;

DROP PROCEDURE IF EXISTS sp_clear_table_if_exists;
DELIMITER $$
CREATE PROCEDURE sp_clear_table_if_exists(IN p_table VARCHAR(64))
BEGIN
	-- 白名单静态 DELETE，禁止动态拼表名 PREPARE
	IF EXISTS (
		SELECT 1 FROM information_schema.tables
		WHERE table_schema = DATABASE() AND table_name = p_table
	) THEN
		CASE p_table
			WHEN 'lmn_sheet_record_detail' THEN DELETE FROM lmn_sheet_record_detail;
			WHEN 'lmn_sheet_record' THEN DELETE FROM lmn_sheet_record;
			WHEN 'lmn_nurse_task' THEN DELETE FROM lmn_nurse_task;
			WHEN 'lmn_surgery' THEN DELETE FROM lmn_surgery;
			WHEN 'lmn_bedside_event' THEN DELETE FROM lmn_bedside_event;
			WHEN 'lmn_bedside_work' THEN DELETE FROM lmn_bedside_work;
			WHEN 'lmn_blood_event' THEN DELETE FROM lmn_blood_event;
			WHEN 'lmn_blood_check' THEN DELETE FROM lmn_blood_check;
			WHEN 'lmn_blood_bag' THEN DELETE FROM lmn_blood_bag;
			WHEN 'lmn_blood_transfusion' THEN DELETE FROM lmn_blood_transfusion;
			WHEN 'lmn_care_item' THEN DELETE FROM lmn_care_item;
			WHEN 'lmn_care_plan' THEN DELETE FROM lmn_care_plan;
			WHEN 'lmn_vital_item' THEN DELETE FROM lmn_vital_item;
			WHEN 'lmn_vital_record' THEN DELETE FROM lmn_vital_record;
			WHEN 'lmn_hand_patient' THEN DELETE FROM lmn_hand_patient;
			WHEN 'lmn_hand_shift' THEN DELETE FROM lmn_hand_shift;
			WHEN 'lmn_allergy' THEN DELETE FROM lmn_allergy;
			WHEN 'lmn_visit_risk' THEN DELETE FROM lmn_visit_risk;
			WHEN 'lmn_visit_staff' THEN DELETE FROM lmn_visit_staff;
			WHEN 'lmn_visit' THEN DELETE FROM lmn_visit;
			WHEN 'lmn_patient' THEN DELETE FROM lmn_patient;
			WHEN 'lmn_med_team_member' THEN DELETE FROM lmn_med_team_member;
			WHEN 'lmn_med_team' THEN DELETE FROM lmn_med_team;
			WHEN 'lmn_app_notice_read' THEN DELETE FROM lmn_app_notice_read;
			WHEN 'lmn_app_notice_recipient' THEN DELETE FROM lmn_app_notice_recipient;
			WHEN 'lmn_app_notice' THEN DELETE FROM lmn_app_notice;
			WHEN 'lmn_qc_check_issue' THEN DELETE FROM lmn_qc_check_issue;
			WHEN 'lmn_qc_check_score' THEN DELETE FROM lmn_qc_check_score;
			WHEN 'lmn_qc_check_record' THEN DELETE FROM lmn_qc_check_record;
			WHEN 'lmn_qc_check_plan' THEN DELETE FROM lmn_qc_check_plan;
			WHEN 'lmn_qc_adverse_action' THEN DELETE FROM lmn_qc_adverse_action;
			WHEN 'lmn_qc_adverse_rca' THEN DELETE FROM lmn_qc_adverse_rca;
			WHEN 'lmn_qc_adverse_event' THEN DELETE FROM lmn_qc_adverse_event;
			WHEN 'his_lab_result_item' THEN DELETE FROM his_lab_result_item;
			WHEN 'his_lab_report' THEN DELETE FROM his_lab_report;
			WHEN 'his_exam_report' THEN DELETE FROM his_exam_report;
			WHEN 'his_order' THEN DELETE FROM his_order;
			WHEN 'lmn_his_inbound_log' THEN DELETE FROM lmn_his_inbound_log;
			WHEN 'lmn_his_outbound_log' THEN DELETE FROM lmn_his_outbound_log;
			WHEN 'lmn_upload_resource' THEN DELETE FROM lmn_upload_resource;
			WHEN 'lmn_sys_refresh_token' THEN DELETE FROM lmn_sys_refresh_token;
			ELSE
				SIGNAL SQLSTATE '45000'
					SET MESSAGE_TEXT = 'sp_clear_table_if_exists: table not in whitelist';
		END CASE;
	END IF;
END$$
DELIMITER ;

SET FOREIGN_KEY_CHECKS = 0;

CALL sp_clear_table_if_exists('lmn_sheet_record_detail');
CALL sp_clear_table_if_exists('lmn_sheet_record');

CALL sp_clear_table_if_exists('lmn_nurse_task');
CALL sp_clear_table_if_exists('lmn_surgery');
CALL sp_clear_table_if_exists('lmn_bedside_event');
CALL sp_clear_table_if_exists('lmn_bedside_work');
CALL sp_clear_table_if_exists('lmn_blood_event');
CALL sp_clear_table_if_exists('lmn_blood_check');
CALL sp_clear_table_if_exists('lmn_blood_bag');
CALL sp_clear_table_if_exists('lmn_blood_transfusion');
CALL sp_clear_table_if_exists('lmn_care_item');
CALL sp_clear_table_if_exists('lmn_care_plan');

CALL sp_clear_table_if_exists('lmn_vital_item');
CALL sp_clear_table_if_exists('lmn_vital_record');

CALL sp_clear_table_if_exists('lmn_hand_patient');
CALL sp_clear_table_if_exists('lmn_hand_shift');

CALL sp_clear_table_if_exists('lmn_allergy');
CALL sp_clear_table_if_exists('lmn_visit_risk');
CALL sp_clear_table_if_exists('lmn_visit_staff');
CALL sp_clear_table_if_exists('lmn_visit');
CALL sp_clear_table_if_exists('lmn_patient');

CALL sp_clear_table_if_exists('lmn_med_team_member');
CALL sp_clear_table_if_exists('lmn_med_team');

CALL sp_clear_table_if_exists('lmn_app_notice_read');
CALL sp_clear_table_if_exists('lmn_app_notice_recipient');
CALL sp_clear_table_if_exists('lmn_app_notice');

CALL sp_clear_table_if_exists('lmn_qc_check_issue');
CALL sp_clear_table_if_exists('lmn_qc_check_score');
CALL sp_clear_table_if_exists('lmn_qc_check_record');
CALL sp_clear_table_if_exists('lmn_qc_check_plan');

CALL sp_clear_table_if_exists('lmn_qc_adverse_action');
CALL sp_clear_table_if_exists('lmn_qc_adverse_rca');
CALL sp_clear_table_if_exists('lmn_qc_adverse_event');

CALL sp_clear_table_if_exists('his_lab_result_item');
CALL sp_clear_table_if_exists('his_lab_report');
CALL sp_clear_table_if_exists('his_exam_report');
CALL sp_clear_table_if_exists('his_order');
CALL sp_clear_table_if_exists('lmn_his_inbound_log');
CALL sp_clear_table_if_exists('lmn_his_outbound_log');

CALL sp_clear_table_if_exists('lmn_upload_resource');
CALL sp_clear_table_if_exists('lmn_sys_refresh_token');

SET FOREIGN_KEY_CHECKS = 1;

DROP PROCEDURE IF EXISTS sp_clear_table_if_exists;

COMMIT;
-- 若结果不对：把上一行 COMMIT 注释掉，改执行 ROLLBACK;
