-- =============================================================================
-- 还原：lmn_blood_flow_step（共 13 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM `lmn_blood_flow_step`;

INSERT INTO `lmn_blood_flow_step` (`id`, `category`, `flow_version`, `action`, `action_name`, `step_type`, `is_entry`, `sort_no`, `required`, `enabled`, `his_writeback`, `scan_json`, `ui_options`, `name`, `remark`, `create_time`, `create_by`, `create_name`, `update_time`, `update_by`, `update_name`) VALUES
('bfs_recv', 'BLOOD', 1, 'RECEIVE', '血袋核收', 'EXEC', 0, 10, 0, 1, 1, '[{"op":"scan","label":"血袋","expect":"plan.barcode","scope":"task"}]', NULL, '血袋核收', '护理发血核对；批量核对也可完成；HIS 直推任务可跳过', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_pre_assess', 'BLOOD', 1, 'PRE_ASSESS', '输血前评估', 'RECORD', 0, 15, 0, 1, 1, '[]', '{"sheetCode":"TRANSFUSION_PRE_ASSESS"}', '输血前评估', '核收后、开始输注前填写；可按院规停用', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', '2026-11-23 02:21:31', 'Admin', '系统管理员'),
('bfs_start', 'BLOOD', 1, 'START', '开始输注', 'EXEC', 0, 20, 1, 1, 1, '[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"},{"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"},{"op":"scan","label":"血袋","expect":"plan.barcode","scope":"task"}]', '{"requireSecondCheck":true}', '开始输注', '默认开始步骤；双人核对由开关控制（开启时自动要求复核人工牌）', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_tour', 'BLOOD', 1, 'TOUR', '输血巡回开始', 'EXEC', 0, 25, 0, 1, 1, '[]', NULL, '输血巡回开始', 'HIRP014 11；开始输注后记录巡回开始，不卡时长', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_observe', 'BLOOD', 1, 'OBSERVE', '开始后观察', 'TOUR', 0, 30, 0, 1, 1, '[]', '{"intervalMinutes":15}', '开始后观察', '开始后 N 分钟巡视；可禁用、可改时长', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', '2026-11-23 02:29:37', 'Admin', '系统管理员'),
('bfs_vital', 'BLOOD', 1, 'VITAL', '输血中体征', 'RECORD', 0, 35, 0, 1, 1, '[]', '{"sheetCode":"TRANSFUSION_VITAL"}', '输血中体征', '输注过程中体征文书；可按院规停用', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_end', 'BLOOD', 1, 'END', '输血结束', 'EXEC', 0, 40, 1, 1, 1, '[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"},{"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"},{"op":"scan","label":"血袋","expect":"plan.barcode","scope":"task"}]', NULL, '输血结束', '默认结束步骤', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_post_observe', 'BLOOD', 1, 'POST_OBSERVE', '结束后观察', 'TOUR', 0, 50, 0, 1, 1, '[]', '{"intervalMinutes":15}', '结束后观察', '结束后 N 分钟巡视；可禁用、可改时长', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', '2026-11-23 02:29:37', 'Admin', '系统管理员'),
('bfs_post_assess', 'BLOOD', 1, 'POST_ASSESS', '输血后评估', 'RECORD', 0, 55, 0, 1, 1, '[]', '{"sheetCode":"TRANSFUSION_POST_ASSESS"}', '输血后评估', '结束后观察后填写疗效与反应；可按院规停用', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_recycle', 'BLOOD', 1, 'RECYCLE', '血袋回收', 'EXEC', 0, 60, 0, 1, 1, '[{"op":"scan","label":"血袋","expect":"plan.barcode","scope":"task"}]', NULL, '血袋回收', '按院规启用；可禁用', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_destroy', 'BLOOD', 1, 'DESTROY', '血袋销毁', 'EXEC', 0, 65, 0, 0, 1, '[{"op":"scan","label":"血袋","expect":"plan.barcode","scope":"task"}]', NULL, '血袋销毁', 'HIRP014 13；血袋销毁通常由输血科完成，按院规启用', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_record', 'BLOOD', 1, 'RECORD', '填写输血记录', 'RECORD', 0, 70, 0, 1, 1, '[]', '{"sheetCode":"TRANSFUSION_RECORD"}', '填写输血记录', '文书归档后完成节点；可禁用', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL),
('bfs_reaction', 'BLOOD', 1, 'REACTION', '输血反应', 'RECORD', 1, 90, 0, 1, 1, '[]', '{"sheetCode":"TRANSFUSION_REACTION","availableStages":["TOUR","OBSERVE","VITAL","END","POST_OBSERVE","POST_ASSESS","RECYCLE","RECORD"]}', '输血反应', '独立入口（is_entry=1）：不推进主链，可停用', '2026-11-11 00:00:00', 'SYSTEM', '系统初始化', NULL, NULL, NULL);

COMMIT;
