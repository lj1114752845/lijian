-- =============================================================================
-- 还原：lmn_vital_day_item（2026-11-23 11:13:43，共 8 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_vital_day_item`;

INSERT INTO `lmn_vital_day_item` (`code`, `name`, `widget`, `source`, `chart_key`, `mapping`, `unit`, `value_min`, `value_max`, `span`, `sort_order`, `enabled`, `suggest_options`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
('intake', '总入量', 'NUMBER', 'IO_SHEET', 'intake', 'io_total_in', 'ml', 0, 20000, 'HALF', 10, 1, NULL, '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('output', '总出量', 'NUMBER', 'IO_SHEET', 'output', 'io_total_out', 'ml', 0, 20000, 'HALF', 20, 1, NULL, '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('urine', '尿量', 'NUMBER', 'IO_SHEET', 'urine', 'io_urine', 'ml', 0, 20000, 'HALF', 30, 1, NULL, '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('stool', '大便', 'SUGGEST', 'IO_SHEET', 'stool', 'io_stool', NULL, NULL, NULL, 'FULL', 40, 1, '["※","*","E/0","E/1","E/2","0","1","2","3"]', '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('drainage', '引流量', 'NUMBER', 'IO_SHEET', 'drainage', 'io_drainage', 'ml', 0, 20000, 'HALF', 50, 1, NULL, '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('height', '身高', 'NUMBER', 'HAND', 'height', NULL, 'cm', 0, 250, 'HALF', 60, 1, NULL, '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('weight', '体重', 'NUMBER', 'HAND', 'weight', NULL, 'kg', 0, 500, 'HALF', 70, 1, NULL, '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('allergy', '过敏药', 'TEXT', 'ALLERGY', 'allergy', NULL, NULL, NULL, NULL, 'FULL', 80, 1, NULL, '2026-11-04 15:40:08', 'SYSTEM', '系统初始化', NULL, NULL, NULL);

COMMIT;
