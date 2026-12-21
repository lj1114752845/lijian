-- =============================================================================
-- 还原：lmn_hand_patient_model（2026-11-23 11:13:43，共 3 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_hand_patient_model`;

INSERT INTO `lmn_hand_patient_model` (`id`, `code`, `name`, `fields_json`, `default_json`, `sort_order`, `enabled`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
(1, 'NORMAL', '普通交班', '[{"code":"focus_note","required":true},{"code":"todo_text","required":false}]', '{"focus_note":"bedNo & \\"床 \\" & name & \\"，\\" & (diagnosis ? diagnosis : \\"无特殊\\") & \\"；病情稳定，按级护理。\\"","todo_text":"本班按级护理，观察病情变化。"}', 10, 1, '2026-09-18 15:20:11', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
(2, 'SBAR', 'SBAR 重点交班', '[{"code":"situation","required":true},{"code":"background","required":true},{"code":"assessment","required":true},{"code":"recommendation","required":true},{"code":"todo_text","required":false}]', '{"situation":"bedNo & \\"床 \\" & name & \\"，\\" & (diagnosis ? diagnosis : \\"无特殊\\") & (riskTags ? \\"；风险：\\" & riskTags : \\"\\") & \\"。\\"","background":"diagnosis ? diagnosis : \\"既往史待补充\\"","assessment":"\\"护理级别：\\" & (nurseLevel ? nurseLevel : \\"未评估\\") & \\"，接班复测生命体征。\\"","recommendation":"床旁交接管路、皮肤及风险防范措施。","todo_text":"本班重点观察病情变化并记录。"}', 20, 1, '2026-09-18 15:20:11', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
(3, 'DISCHARGE', '出院交班', '[{"code":"focus_note","required":true}]', '{"focus_note":"bedNo & \\"床 \\" & name & \\"，本班出院，已完成出院宣教。\\""}', 30, 1, '2026-09-18 15:20:11', 'SYSTEM', '系统初始化', NULL, NULL, NULL);

COMMIT;
