-- =============================================================================
-- 还原：lmn_hand_patient_model_rule（2026-11-23 11:13:43，共 2 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_hand_patient_model_rule`;

INSERT INTO `lmn_hand_patient_model_rule` (`id`, `model_code`, `priority`, `match_json`, `ward_code`, `enabled`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
(7, 'NORMAL', 10, 'true', '', 1, '2026-09-18 15:20:11', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
(8, 'SBAR', 100, 'nurseLevel = "SPECIAL" or $contains(riskTags, "危") or $contains(riskTags, "重")', '', 1, '2026-09-18 15:20:11', 'SYSTEM', '系统初始化', NULL, NULL, NULL);

COMMIT;
