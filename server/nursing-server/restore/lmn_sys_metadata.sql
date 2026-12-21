-- =============================================================================
-- 还原：lmn_sys_metadata（2026-11-23 11:13:42，共 51 行）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE FROM lmn_sys_metadata;

INSERT INTO lmn_sys_metadata (`enabled`, `category`, `code`, `name`, `sort_order`, `reserved1`, `reserved2`, `remark`, `create_time`, `create_by`, `create_name`) VALUES
(1, 'ADVERSE_EVENT_TYPE', 'FALL', '跌倒', 10, '{
  "occurredAt": Item.OCCUR_TIME.Value,
  "severity": Item.SEVERITY.Value,
  "title": Item.TITLE.Value,
  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.INJURY.Text ? "伤害程度：" & Item.INJURY.Text : ""),
  "immediateAction": Item.ACTION.Value
}', NULL, '含坠床发生报告 AE_FALL / AE_BEDFALL；createAdverse.eventType=FALL', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'ADVERSE_EVENT_TYPE', 'PRESSURE', '压疮', 20, '{
  "occurredAt": Item.OCCUR_TIME.Value,
  "severity": Item.SEVERITY.Value,
  "title": Item.TITLE.Value,
  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.NEW_STAGE.Text ? "新发分期：" & Item.NEW_STAGE.Text : ""),
  "immediateAction": Item.ACTION.Value
}', NULL, 'AE_PI → PRESSURE', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'ADVERSE_EVENT_TYPE', 'UNPLANNED_EXTUBATION', '非计划拔管', 30, '{
  "occurredAt": Item.OCCUR_TIME.Value,
  "severity": Item.SEVERITY.Value,
  "title": Item.TITLE.Value,
  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.OCCUR_TYPE.Text ? "发生类型：" & Item.OCCUR_TYPE.Text : ""),
  "immediateAction": Item.ACTION.Value
}', NULL, 'AE_TUBE → UNPLANNED_EXTUBATION', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'ADVERSE_EVENT_TYPE', 'MED_ERROR', '给药错误', 40, '{
  "occurredAt": Item.OCCUR_TIME.Value,
  "severity": Item.SEVERITY.Value,
  "title": Item.TITLE.Value,
  "description": Item.DESC.Value,
  "immediateAction": Item.ACTION.Value
}', NULL, '台账可选；默认无 AE_* 自动规则', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'ADVERSE_EVENT_TYPE', 'OTHER', '其他', 90, '{
  "occurredAt": Item.OCCUR_TIME.Value,
  "severity": Item.SEVERITY.Value,
  "title": Item.TITLE.Value,
  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.RISK_TYPE.Text ? "事件类型：" & Item.RISK_TYPE.Text : ""),
  "immediateAction": Item.ACTION.Value
}', NULL, 'AE_OTHER → OTHER', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'ALLERGY_TYPE', 'DRUG', '药物', 10, NULL, NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'ALLERGY_TYPE', 'FOOD', '食物', 20, NULL, NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'ALLERGY_TYPE', 'OTHER', '其它', 90, NULL, NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'NURSE_LEVEL', 'SPECIAL', '特', 0, '#F5BCBC', NULL, '病情危重，需随时抢救；24小时专人护理；reserved1=床卡/列表背景色', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'NURSE_LEVEL', 'I', 'Ⅰ', 10, '#F7D0D0', NULL, '病情严重或术后须严格卧床；每1小时巡视；reserved1=背景色', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'NURSE_LEVEL', 'II', 'Ⅱ', 20, '#F5E0B8', NULL, '病情较稳定，生活部分自理；每2小时巡视；reserved1=背景色', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'NURSE_LEVEL', 'III', 'Ⅲ', 30, '#D4EBDA', NULL, '病情稳定，生活基本自理；每3小时巡视；reserved1=背景色', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'DANGER', '危', 10, '#C0392B', NULL, '病危。出现：HIS 就诊 dangerLevel=DANGER/危/病危（入院/更新同步写本标）。床卡危重筛选；交班重点。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'SERIOUS', '重', 20, '#E67E22', NULL, '病重。出现：HIS dangerLevel=SERIOUS/重/病重。与 DANGER 互斥（HIS 源）；床卡病重筛选。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'ALLERGY', '敏', 25, '#E74C3C', NULL, '过敏。出现：HIS PATIENT_ALLERGY 仍有有效条目，或护理端过敏史。给药/皮试前须核对（知识库皮试/给药）。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'ISOLATION', '隔', 28, '#9B59B6', NULL, '隔离。出现：HIS PATIENT_ISOLATION isolationFlag=true（名称可用 isolationName）。感染防控；取消则清标。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'FALL', '跌', 30, '#F1C40F', 'QC', '跌倒风险。出现：Morse 中/高危或护理规则 FALL_* 自动打标。文书 RISK_FALL；对齐 NQI-07。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'BED_FALL', '坠', 35, '#F39C12', 'QC', '坠床风险。出现：坠床评估/规则打标。NQI-07 跌倒含坠床；与 FALL 可并存。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'PRESSURE', '压', 40, '#8E44AD', 'QC', '压力性损伤风险。出现：Braden 风险或 PI_* 规则。文书 RISK_PI；对齐 NQI-08。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'PIPE', '导管', 50, '#3498DB', 'QC', '导管相关风险。出现：导管评估/规则。防非计划拔管；文书 RISK_TUBE；对齐 NQI-09/10。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'RESTRAINT', '约', 55, '#7F8C8D', 'QC', '身体约束。出现：约束评估/规则 RESTRAINT_*。文书 RISK_RESTRAINT；对齐 NQI-06（约束率）。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'VTE', '栓', 56, '#922B21', 'QC', '静脉血栓栓塞风险。出现：ASSESS_VTE / VTE_* 中高危。入院 24h 内必评（知识库评估）。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'NUTRITION', '养', 57, '#27AE60', 'QC', '营养风险。出现：NRS-2002≥3 或营养规则。提示启动营养支持评估（知识库 NRS-2002）。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'PAIN', '痛', 58, '#E91E63', 'QC', '中重度疼痛。出现：疼痛评分≥4（院配阈值）或 PAIN 规则。须复评与干预（知识库疼痛）。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'SURGERY', '术', 60, '#1ABC9C', NULL, '手术相关。出现：HIS SURGERY_SCHEDULED 有未取消手术安排（同步写本标+术前准备任务）；全部取消则清标。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'NPO', '禁', 70, '#16A085', NULL, '禁食禁饮。出现：禁食医嘱或术前禁食规则。手术日常见；恢复进食后清标。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'ASPIRATION', '吸', 71, '#D35400', 'QC', '误吸/吞咽风险。出现：意识障碍、鼻饲、吞咽评估阳性或规则打标。防误吸措施。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'WANDER', '走', 72, '#2980B9', 'QC', '防走失。出现：认知障碍/老年高危或院配规则。须陪护与门禁留意（院配启用）。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'RISK_TAG', 'SUICIDE', '自', 73, '#2C3E50', 'QC', '防自杀/自伤。出现：精神科评估或院配高危规则。须按院内自杀防范制度执行。', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'SHEET_CATEGORY', 'RISK', '风险', 10, NULL, NULL, 'NQI-06/07/08/09：跌倒、坠床、压力性损伤、导管滑脱、约束及其它风险（仅评估，不含发生）', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'EVENT', '事件发生', 15, NULL, NULL, '临床事件发生报告；归档后规则生成质控不良事件', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'PSYCH', '精神科专用', 16, NULL, NULL, '精神科病房常用他评量表（NOSIE/NGASR/BVC/BPRS）', CURRENT_TIMESTAMP, 'SYSTEM', '文书分类种子'),
(1, 'SHEET_CATEGORY', 'QC', '质控整改', 18, NULL, NULL, '不良事件整改专用文书；评估隐藏，不进评估目录', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'CATHETER', '导管', 20, NULL, NULL, '对齐 NQI-10 导管相关感染预防', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'RESP', '呼吸机相关', 30, NULL, NULL, '对齐 NQI-11', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'LEVEL', '护理级别', 40, NULL, NULL, '对齐 NQI-12 / 分级护理制度', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'ASSESS', '综合评估', 50, NULL, NULL, '入院评估、ADL、疼痛、GCS、营养、VTE 等基础护理文书', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'RECORD', '护理记录', 55, NULL, NULL, '一般/危重护理记录、出入量、皮试、出院/转科交接等', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'EDU', '宣教告知', 60, NULL, NULL, '健康教育与安全告知', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'HIDDEN', '隐藏类', 80, NULL, NULL, '子文书等；评估隐藏，不进评估目录', CURRENT_TIMESTAMP, 'SYSTEM', 'NHC种子'),
(1, 'SHEET_CATEGORY', 'TEST', '测试类别', 90, NULL, NULL, '文书机制测试文书（dom/CE 两轨对照）', CURRENT_TIMESTAMP, 'SYSTEM', '文书分类种子'),
(1, 'VISIT_STATUS', 'IN', '在院', 10, '1', NULL, '在院在床', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VISIT_STATUS', 'OUT', '出院', 20, '0', NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VISIT_STATUS', 'WARD_IN', '入病区', 30, '1', NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VISIT_STATUS', 'WARD_OUT', '出病区', 40, '0', NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VISIT_STATUS', 'CANCEL_WARD_IN', '取消入病区', 50, '0', NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VISIT_STATUS', 'CANCEL_WARD_OUT', '取消出病区', 60, '1', NULL, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VISIT_STATUS', 'TRANSFER', '转科/转病区', 70, '1', NULL, '流转中仍按在床处理', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VITAL_ENTRY_MODE', 'ROUTINE', '常规', 10, NULL, NULL, '固定时点 2/6/10/14/18/22；排第一即为默认模式', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VITAL_ENTRY_MODE', 'FREE', '自由时间', 20, NULL, NULL, '任意时分录入，保留分钟', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
(1, 'VITAL_ENTRY_MODE', 'H24', '24小时', 30, NULL, NULL, '0–23 整点录入', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');

COMMIT;
