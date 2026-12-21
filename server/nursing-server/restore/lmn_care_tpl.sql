-- =============================================================================
-- 还原：lmn_care_tpl（2026-11-23 11:13:43，共 17 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_care_tpl`;

INSERT INTO `lmn_care_tpl` (`code`, `name`, `memo`, `ward_scope`, `enabled`, `sort_no`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
('FALL_CARE', '跌倒防护', '默认打标；其余措施归档弹窗勾选', '*', 1, 10, '2026-09-18 20:08:03', 'SYSTEM', '系统初始化', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('BEDFALL_CARE', '坠床防护', '默认打标；其余措施可选', '*', 1, 20, '2026-10-12 22:47:51', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('PI_CARE', '压疮防护', '默认打标；其余措施可选', '*', 1, 30, '2026-10-12 22:47:51', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('TUBE_CARE', '导管防护', '默认打标；其余措施可选', '*', 1, 40, '2026-10-12 22:47:51', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('RESTRAINT_CARE', '约束观察', '默认打标；其余措施可选', '*', 1, 50, '2026-10-12 22:47:51', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('VTE_CARE', 'VTE 预防', '默认打标；其余措施可选', '*', 1, 60, '2026-10-12 22:47:51', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('NUT_CARE', '营养风险随访', '默认打标；其余措施可选', '*', 1, 70, '2026-10-12 22:47:51', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('PAIN_CARE', '疼痛复评', '默认打标；复评为巡视措施', '*', 1, 80, '2026-10-12 22:47:51', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('ADMIT_CARE', '入院必评文书', '入院评估归档后默认派发必评文书任务', '*', 1, 90, '2026-10-13 00:45:11', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('SKIN_RESULT_CARE', '皮试结果', '皮试核对完成后推进床旁结果填报', '*', 1, 100, '2026-10-13 00:45:11', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('FALL_EVENT_CARE', '跌倒发生后复评', '发生报告归档后默认派发 Morse 复评', '*', 1, 110, '2026-10-14 15:31:39', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('BEDFALL_EVENT_CARE', '坠床发生后复评', '发生报告归档后默认派发坠床复评', '*', 1, 120, '2026-10-14 15:31:39', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('PI_EVENT_CARE', '压疮发生后复评', '发生报告归档后默认派发 Braden 复评', '*', 1, 130, '2026-10-14 15:31:39', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('TUBE_EVENT_CARE', '导管发生后复评', '发生报告归档后默认派发导管复评', '*', 1, 140, '2026-10-14 15:31:39', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('TX_CARE', '输血巡视', '输血开始出站成功后默认派发单次巡视', '*', 1, 150, '2026-11-07 16:46:00', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('PRE_OP_CARE', '术前准备', '收到手术安排后默认派发术前准备措施', '*', 1, 160, '2026-11-12 21:20:00', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules'),
('REHAB_CARE', '康复指导', '收到康复计划通知（CUSTOM）后默认派发康复指导措施', '*', 1, 170, '2026-11-16 19:11:38', 'SYSTEM', 'seedCareRules', '2026-11-20 03:09:25', 'SYSTEM', 'seedCareRules');

COMMIT;
