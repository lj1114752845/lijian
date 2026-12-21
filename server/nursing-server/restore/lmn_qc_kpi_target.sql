-- =============================================================================
-- 还原：lmn_qc_kpi_target（2026-11-23 11:13:43，共 5 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_qc_kpi_target`;

INSERT INTO `lmn_qc_kpi_target` (`indicator_code`, `ward_code`, `target_value`, `enabled`, `remark`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
('NQI_06', NULL, 5, 1, '身体约束率% 院内参考目标', '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_07A', NULL, 0.5, 1, '跌倒发生率‰ 院内参考目标（可改）', '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_08', NULL, 0.05, 1, '院内2期+压疮发生率% 院内参考目标', '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_09', NULL, 1, 1, '非计划拔管率‰ 简化分母=床日（正式应按导管日）', '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_AE', NULL, 0, 1, '已发生不良事件件数；目标0表示有即关注', '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL);

COMMIT;
