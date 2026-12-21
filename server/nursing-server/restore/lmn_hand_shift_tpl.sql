-- =============================================================================
-- 还原：lmn_hand_shift_tpl（2026-11-23 11:13:43，共 3 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_hand_shift_tpl`;

INSERT INTO `lmn_hand_shift_tpl` (`id`, `scope`, `ward_code`, `code`, `name`, `sort_order`, `start_time`, `end_time`, `enabled`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
(1, 'GLOBAL', '', 'DAY', '白班', 10, '08:00', '16:00', 1, '2026-09-18 15:20:10', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
(2, 'GLOBAL', '', 'EVENING', '小夜', 20, '16:00', '22:00', 1, '2026-09-18 15:20:10', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
(3, 'GLOBAL', '', 'NIGHT', '大夜', 30, '22:00', '08:00', 1, '2026-09-18 15:20:10', 'SYSTEM', '系统初始化', NULL, NULL, NULL);

COMMIT;
