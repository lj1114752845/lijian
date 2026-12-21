-- =============================================================================
-- 还原：lmn_vital_sign_item（2026-11-23 11:13:43，共 6 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_vital_sign_item`;

INSERT INTO `lmn_vital_sign_item` (`code`, `name`, `kind`, `unit`, `value_min`, `value_max`, `sort_order`, `enabled`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
('temp', '体温', 'CHART', '℃', 25, 47, 10, 1, '2026-11-08 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('pulse', '脉搏', 'CHART', '次/分', 10, 300, 20, 1, '2026-11-08 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('hr', '心率', 'CHART', '次/分', 10, 300, 30, 1, '2026-11-08 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('resp', '呼吸', 'CHART', '次/分', 0, 120, 40, 1, '2026-11-08 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bp', '血压', 'CHART', 'mmHg', 0, 300, 50, 1, '2026-11-08 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('pain', '疼痛', 'CHART', '分', 0, 10, 60, 1, '2026-11-08 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL);

COMMIT;
