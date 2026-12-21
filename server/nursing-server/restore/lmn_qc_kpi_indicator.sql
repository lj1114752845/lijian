-- =============================================================================
-- 还原：lmn_qc_kpi_indicator（2026-11-23 11:13:43，共 5 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_qc_kpi_indicator`;

INSERT INTO `lmn_qc_kpi_indicator` (`code`, `name`, `unit_code`, `unit_label`, `multiplier`, `rate_scale`, `direction`, `enabled`, `sort_order`, `description`, `calc_proc`, `formula_rev`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
('NQI_07A', '跌倒发生率', 'PER_MILL', '‰', 1000, 6, 'DOWN', 1, 10, '跌倒已发生不良事件例次 ÷ 实际占用床日 ×1000‰（口径在 usp_qc_kpi_calc）', 'usp_qc_kpi_calc', 1, '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_08', '院内压疮发生率', 'PERCENT', '%', 100, 6, 'DOWN', 1, 20, '压疮已发生例数 ÷（期初在院+新入院）×100%（口径在 usp_qc_kpi_calc）', 'usp_qc_kpi_calc', 1, '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_06', '身体约束率', 'PERCENT', '%', 100, 6, 'DOWN', 1, 30, 'RESTRAINT 在监人日 ÷ 占用床日 ×100%（口径在 usp_qc_kpi_calc）', 'usp_qc_kpi_calc', 1, '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_09', '非计划拔管率', 'PER_MILL', '‰', 1000, 6, 'DOWN', 1, 40, '非计划拔管例次 ÷ 占用床日 ×1000‰（口径在 usp_qc_kpi_calc）', 'usp_qc_kpi_calc', 1, '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL),
('NQI_AE', '已发生不良事件件数', 'COUNT', '件', 1, 0, 'DOWN', 1, 50, '已发生且非草稿/退回不良事件件数（口径在 usp_qc_kpi_calc）', 'usp_qc_kpi_calc', 1, '2026-11-05 19:26:09', 'SYSTEM', '系统', NULL, NULL, NULL);

COMMIT;
