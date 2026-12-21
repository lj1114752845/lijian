-- =============================================================================
-- 还原：lmn_sys_config（2026-11-23 11:13:42，共 23 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM lmn_sys_config;

INSERT INTO lmn_sys_config (`enabled`, `cfg_group`, `cfg_key`, `cfg_value`, `name`, `remark`, `sort_no`, `create_time`, `create_by`, `create_name`) VALUES
(1, 'AUTH', 'CAPTCHA_ENABLED', 'false', '登录验证码', 'true=登录须图形验证码；false=关闭；缺行同 true', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'EXTRACT', 'IO_LINE', '{"recTime": Item.REC_TIME.Value, "totalIn": Item.TOTAL_IN.Value, "totalOut": Item.TOTAL_OUT.Value, "urine": Item.URINE_ML.Value, "stool": Item.STOOL.Value, "drainage": Item.DRAINAGE_ML.Value}', '出入量行抽数', 'JSONata；输出对象', 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'HOSPITAL', 'HOSPITAL_NAME', '立健示范医院', '医院名称', '登录页/页眉展示名', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'HOSPITAL', 'HOSPITAL_LOGO', NULL, '医院 Logo URL', '仅 http(s) 或以 / 开头的路径', 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'MED_EXEC', 'ROUTE_MODE_MAP', '{"PO":"ORAL","ORAL":"ORAL","IM":"INJECT","SC":"INJECT","ID":"INJECT","IVP":"INJECT","IVPUSH":"INJECT","IV":"INFUSION","IVD":"INFUSION","IVGTT":"INFUSION","PUMP":"INFUSION"}', '途径码→用药形态', 'JSON：途径码→ORAL|INJECT|INFUSION；用药执行入站缺码或未映射直接报错', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC', 'ADVERSE_ACTION_PRESETS', '交接班核查；人员培训；流程修订；巡视强化；标识定位；文书补全；风险告知', '不良事件整改措施主题快捷项', '点选填入措施内容（措施组名）；具体执行用子措施。一行一条或；分隔；空则无快捷项', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC', 'ADVERSE_ASSIGNEE_ROLES', 'HEAD_NURSE；NURSE', '不良事件整改责任人角色', '角色编码一行一个或；分隔，顺序即下拉排序；空=该病区全部启用账号', 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC', 'CHECK_ASSIGNEE_ROLES', 'HEAD_NURSE；NURSE', '质控检查执行人角色', '角色编码一行一个或；分隔，顺序即下拉排序；空=该病区全部启用账号', 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC', 'RISK_ASSIGNEE_ROLES', 'HEAD_NURSE；NURSE', '高危风险加码责任人角色', '角色编码一行一个或；分隔，顺序即下拉排序；空=该病区全部启用账号', 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC_CATEGORY', 'people', '交接遗漏；沟通不到位；培训不足；人力不足；未落实双人核对', '人员', '#38bdf8', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC_CATEGORY', 'machine', '设备故障；报警未开启或关闭；维护不及时', '设备', '#2dd4bf', 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC_CATEGORY', 'material', '物品缺失；标识不清；药品放置不当', '物品', '#fbbf24', 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC_CATEGORY', 'method', '流程未执行；评估不及时；巡视不到位；制度知晓不足', '方法', '#818cf8', 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'QC_CATEGORY', 'environment', '地面湿滑；照明不足；床档未拉起；通道堵塞', '环境', '#34d399', 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'SHEET', 'PAGE_MARGINS', '100,80,100,80', '文书页边距', 'CE 纸张 margins：[上,右,下,左] px；逗号分隔；与 canvas-editor 默认一致', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'TASK', 'ST_DUE_MINUTES', '60', '单次(ST)超时分钟', 'due=计划时间+该分钟；0=生成后即可能超时', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'TASK', 'his_skin_result', '{"sheetCode":"SKIN_TEST"}', '皮试结果文书', '仅 sheetCode；扫码在 lmn_bedside_flow_step', 45, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'TASK', 'his_task', '{"beforeComplete":[]}', 'HIS 下发', '任务类型配置 JSON', 85, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VITAL', 'EDIT_WINDOW_HOURS', '12', '体温单可编辑时限(小时)', '滑动窗；范围 1–168', 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VITAL', 'IO_SHEET_CODE', 'IO_RECORD', '出入量文书码', '体温单从哪张文书抽合计', 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VITAL', 'IO_MAP_REC_TIME', 'REC_TIME', '出入量时间项码', '按 field_code 关联明细；默认 REC_TIME；项内日期时间否则归档时间', 21, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');

COMMIT;
