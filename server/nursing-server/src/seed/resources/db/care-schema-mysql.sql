-- 护理计划规则引擎 + 任务实例（MySQL）
-- 完整建库随 createSheetTables 执行；无增量补丁。
--
-- 分层：lmn_care_tpl/模板 → lmn_care_rule/规则 → lmn_care_plan+lmn_care_item/患者实例 → lmn_nurse_task/待办

DROP TABLE IF EXISTS lmn_care_rule_run;
DROP TABLE IF EXISTS lmn_care_rule_log;
DROP TABLE IF EXISTS lmn_care_open_event;
DROP TABLE IF EXISTS lmn_nurse_task;
DROP TABLE IF EXISTS lmn_care_item;
DROP TABLE IF EXISTS lmn_care_plan;
DROP TABLE IF EXISTS lmn_care_rule;
DROP TABLE IF EXISTS lmn_care_tpl_item;
DROP TABLE IF EXISTS lmn_care_tpl;

CREATE TABLE lmn_care_tpl (
	code VARCHAR(64) NOT NULL COMMENT '计划模板编码',
	name VARCHAR(100) NOT NULL COMMENT '显示名',
	memo VARCHAR(256) NULL COMMENT '备注',
	ward_scope VARCHAR(512) NOT NULL DEFAULT '*' COMMENT '病区范围：* 全部；否则逗号分隔多选病区码',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	sort_no INT NOT NULL DEFAULT 0 COMMENT '排序，小先',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_care_tpl PRIMARY KEY (code),
	CONSTRAINT ck_lmn_care_tpl_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='护理计划模板';

CREATE TABLE lmn_care_tpl_item (
	id CHAR(32) NOT NULL COMMENT '主键',
	tpl_code VARCHAR(64) NOT NULL COMMENT '所属模板',
	item_code VARCHAR(64) NOT NULL COMMENT '措施编码',
	item_name VARCHAR(200) NOT NULL COMMENT '措施名称',
	freq VARCHAR(64) NULL COMMENT '仅 patrol：ST / QD·BID·TID / q2h·q30m',
	exec_type VARCHAR(32) NOT NULL DEFAULT 'patrol' COMMENT 'patrol|sheet|risk_tag',
	exec_ref VARCHAR(64) NULL COMMENT 'sheet 码或风险标 code',
	exec_action VARCHAR(32) NULL COMMENT 'risk_tag:set|clear；普通 sheet 空；皮试结果 sheet=his_skin_result',
	auto_exec TINYINT NOT NULL DEFAULT 0 COMMENT '1=开模板直接执行，不进勾选',
	exec_limit INT NULL COMMENT '仅间隔措施本就诊累计生成次数：NULL/-1=不限；N≥1=上限；ST 忽略',
	evidence_reqs MEDIUMTEXT NULL COMMENT '可选证据要求 JSON：[{name,requireNote,requirePhoto,requireVideo,requireFile}]；空=无需交证',
	before_complete MEDIUMTEXT NULL COMMENT '完成前置扫码 JSON 数组：[{op,label,expect,scope}]；空=开任务快照为空数组（不跟类型默认）',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	sort_no INT NOT NULL DEFAULT 0 COMMENT '排序',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_care_tpl_item PRIMARY KEY (id),
	CONSTRAINT uk_lmn_care_tpl_item UNIQUE (tpl_code, item_code),
	CONSTRAINT ck_lmn_care_tpl_item_enabled CHECK (enabled IN (0, 1)),
	CONSTRAINT ck_lmn_care_tpl_item_auto CHECK (auto_exec IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='计划模板措施';

CREATE INDEX idx_lmn_care_tpl_item_tpl ON lmn_care_tpl_item (tpl_code, enabled, sort_no);

CREATE TABLE lmn_care_rule (
	code VARCHAR(64) NOT NULL COMMENT '规则编码',
	name VARCHAR(100) NOT NULL COMMENT '显示名',
	source_type VARCHAR(32) NOT NULL COMMENT '触发源：SHEET（二期可扩 ADVICE/TPR）',
	source_code VARCHAR(64) NOT NULL COMMENT '源对象码，如文书 RISK_FALL',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	priority INT NOT NULL DEFAULT 100 COMMENT '同触发源内越大越先求值',
	ward_scope VARCHAR(512) NOT NULL DEFAULT '*' COMMENT '病区范围：* 全部；否则逗号分隔多选病区码',
	branches_json LONGTEXT NOT NULL COMMENT '有序分支 [{when,then},…]；短路取首个命中，皆不命中空操作',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_care_rule PRIMARY KEY (code),
	CONSTRAINT ck_lmn_care_rule_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='护理计划触发规则（实施配置）';

CREATE INDEX idx_lmn_care_rule_source ON lmn_care_rule (source_type, source_code, enabled, priority);

-- 规则失败可观测：不落库，写独立日志 nursing-care-rule-fail.log（logger care.rule.fail）

CREATE TABLE lmn_care_plan (
	id CHAR(32) NOT NULL COMMENT '主键',
	status TINYINT NOT NULL COMMENT '1 生效 / 2 已停止 / 3 已取消',
	patient_id VARCHAR(64) NOT NULL COMMENT '患者主索引',
	visit_id VARCHAR(64) NULL COMMENT '就诊 ID',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
	ward_code VARCHAR(64) NULL COMMENT '病区编码',
	tpl_code VARCHAR(64) NOT NULL COMMENT '计划包模板编码',
	tpl_name VARCHAR(100) NOT NULL COMMENT '计划包模板名称',
	source_rule_code VARCHAR(64) NULL COMMENT '来源规则编码',
	source_reason VARCHAR(255) NULL COMMENT '开立原因说明',
	source_record_id CHAR(32) NULL COMMENT '来源文书记录 ID',
	source_sheet_code VARCHAR(64) NULL COMMENT '来源文书编码',
	start_time DATETIME NOT NULL COMMENT '计划开始时间',
	stop_time DATETIME NULL COMMENT '计划停止时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_care_plan PRIMARY KEY (id),
	CONSTRAINT ck_lmn_care_plan_status CHECK (status IN (1, 2, 3))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者护理计划实例';

CREATE INDEX idx_lmn_care_plan_cure ON lmn_care_plan (cure_no, status);
CREATE INDEX idx_lmn_care_plan_visit_tpl ON lmn_care_plan (visit_id, tpl_code, status);
CREATE UNIQUE INDEX uk_lmn_care_plan_cure_tpl ON lmn_care_plan (cure_no, tpl_code);

CREATE TABLE lmn_care_item (
	id CHAR(32) NOT NULL COMMENT '主键',
	plan_id CHAR(32) NOT NULL COMMENT '所属 lmn_care_plan.id',
	status TINYINT NOT NULL COMMENT '1 生效 / 2 已停止 / 3 已取消',
	item_code VARCHAR(64) NOT NULL COMMENT '措施编码',
	item_name VARCHAR(200) NOT NULL COMMENT '措施名称',
	freq VARCHAR(64) NULL COMMENT 'ST 单次 / QD·BID·TID / q2h·q12h·q24h 间隔',
	exec_limit INT NULL COMMENT '开立时次数快照：仅间隔措施，-1=不限，N≥1=上限',
	open_event_id VARCHAR(128) NOT NULL COMMENT '本次开立事件；同事件同措施只开一次',
	source_record_id CHAR(32) NULL COMMENT '来源评估文书记录 ID',
	source_record_time DATETIME(6) NULL COMMENT '来源评估记录时间快照；新旧评估排序',
	source_submit_time DATETIME(6) NULL COMMENT '来源评估提交时间快照；同秒排序',
	next_plan_time DATETIME NULL COMMENT '间隔滚动水位；ST 为空',
	horizon_hours INT NOT NULL DEFAULT 24 COMMENT '保留字段；追赶上限见滚动服务单次最多 48 条',
	start_time DATETIME NOT NULL COMMENT '措施开始时间',
	stop_time DATETIME NULL COMMENT '措施停止时间',
	source_rule_code VARCHAR(64) NULL COMMENT '来源规则编码',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_care_item PRIMARY KEY (id),
	CONSTRAINT ck_lmn_care_item_status CHECK (status IN (1, 2, 3))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者护理措施实例；按 freq 生成 lmn_nurse_task';

CREATE INDEX idx_lmn_care_item_plan ON lmn_care_item (plan_id, status);
CREATE INDEX idx_lmn_care_item_roll ON lmn_care_item (status, next_plan_time);
CREATE INDEX idx_lmn_care_item_cure ON lmn_care_item (plan_id, item_code, status);
CREATE UNIQUE INDEX uk_lmn_care_item_open_event ON lmn_care_item (open_event_id, plan_id, item_code);

CREATE TABLE lmn_care_open_event (
	open_event_id VARCHAR(128) NOT NULL COMMENT '开立事件 ID；兼容 HIS 长事件 ID',
	event_kind VARCHAR(16) NOT NULL COMMENT 'AUTO 规则默认项 / SELECT 护士确认项',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
	tpl_code VARCHAR(64) NOT NULL COMMENT '护理模板',
	plan_id CHAR(32) NULL COMMENT '本次开立计划',
	create_time DATETIME NOT NULL COMMENT '首次处理时间',
	CONSTRAINT pk_lmn_care_open_event PRIMARY KEY (open_event_id, event_kind, tpl_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='护理措施开立事件幂等';

CREATE TABLE lmn_nurse_task (
	id CHAR(32) NOT NULL COMMENT '主键',
	care_item_id CHAR(32) NULL COMMENT '所属 lmn_care_item.id（TASK 措施）；非护理措施任务为空',
	task_type VARCHAR(64) NOT NULL COMMENT '业务类型：his_* / patrol / sheet',
	title VARCHAR(200) NOT NULL COMMENT '任务标题',
	content VARCHAR(1000) NULL COMMENT '任务内容',
	usage_text VARCHAR(200) NULL COMMENT '用法说明',
	freq VARCHAR(64) NULL COMMENT '频次',
	status TINYINT NOT NULL COMMENT '结论码(WorkStatus)：-1 未完成 / 1 已完成 / 2 未执行取消 / 4 已执行作废 / 5 未执行(拒药挂起) / 6 无需执行(手术通知等告知任务)；逾期与超时完成不落库，按 due_time/complete_time 推导',
	/** 列表排序物化：仅 status = -1（待办）置顶；写路径随 status 维护 */
	list_open TINYINT NOT NULL DEFAULT 1 COMMENT '1 待办(status=-1) / 0 其余；列表 ORDER BY 用',
	/** 列表排序时间：开放=create/plan；完成=complete；取消等=update */
	list_rank_time DATETIME NOT NULL COMMENT '列表排序时间；写路径随状态维护',
	patient_id VARCHAR(64) NOT NULL DEFAULT '' COMMENT '病人主索引；病区级任务可空串',
	visit_id VARCHAR(64) NULL COMMENT '就诊 ID',
	cure_no VARCHAR(64) NOT NULL DEFAULT '' COMMENT '诊疗号；病区级任务可空串',
	ward_code VARCHAR(64) NULL COMMENT '病区级任务锚点（无就诊号时病区列表用）',
	plan_time DATETIME NULL COMMENT '计划执行时间',
	due_time DATETIME NULL COMMENT '截止时间',
	assignee_emp_no VARCHAR(64) NULL COMMENT '指派责任人工号；有值仅本人可见；空则病区列表再按就诊责护过滤',
	assignee_name VARCHAR(100) NULL COMMENT '指派责任人姓名',
	executor_emp_no VARCHAR(64) NULL COMMENT '执行人工号',
	executor_name VARCHAR(100) NULL COMMENT '执行人姓名',
	source_type VARCHAR(32) NOT NULL DEFAULT 'CARE_RULE' COMMENT 'CARE_RULE/HIS_EXEC/HIS_TASK/MANUAL/SHEET/RISK_MEASURE/SURGERY',
	source_ref_id VARCHAR(128) NULL COMMENT '外部主键：execPlanId/dispense_no/cureNo:surgeryId:step 等；危急值主键在 lmn_critical_value',
	source_event VARCHAR(64) NULL COMMENT '来源事件码',
	source_record_id CHAR(32) NULL COMMENT '来源文书记录 ID',
	source_sub_code VARCHAR(64) NULL COMMENT '来源规则 code',
	sheet_code VARCHAR(64) NULL COMMENT '关联文书编码',
	payload LONGTEXT NULL COMMENT '任务载荷 JSON',
	complete_time DATETIME NULL COMMENT '完成时间',
	complete_by VARCHAR(64) NULL COMMENT '完成人工号',
	complete_name VARCHAR(100) NULL COMMENT '完成人姓名',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_nurse_task PRIMARY KEY (id),
	CONSTRAINT ck_lmn_nurse_task_status CHECK (status IN (-1, 1, 2, 4, 5, 6))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='护理执行任务实例';

CREATE INDEX idx_lmn_nurse_task_cure ON lmn_nurse_task (cure_no, status, plan_time);
CREATE INDEX idx_lmn_nurse_task_visit ON lmn_nurse_task (visit_id, status);
/** 滚动 markOverdue：status=1 AND due_time < now */
CREATE INDEX idx_lmn_nurse_task_overdue ON lmn_nurse_task (status, due_time);
CREATE INDEX idx_lmn_nurse_task_type ON lmn_nurse_task (task_type, status);
CREATE INDEX idx_lmn_nurse_task_care_item ON lmn_nurse_task (care_item_id, status, plan_time);
CREATE UNIQUE INDEX uk_lmn_nurse_task_care_item_time ON lmn_nurse_task (care_item_id, plan_time);
CREATE UNIQUE INDEX uk_lmn_nurse_task_source_ref ON lmn_nurse_task (source_type, source_ref_id);
CREATE INDEX idx_lmn_nurse_task_source ON lmn_nurse_task (source_type, status, plan_time);
CREATE INDEX idx_lmn_nurse_task_assignee ON lmn_nurse_task (assignee_emp_no, status);
/** 病区列表：开放置顶 + 时间倒序（替代 CASE status 排序） */
CREATE INDEX idx_lmn_nurse_task_ward_list ON lmn_nurse_task (ward_code, list_open, list_rank_time);
CREATE INDEX idx_lmn_nurse_task_cure_list ON lmn_nurse_task (cure_no, list_open, list_rank_time);

-- 措施模板 + 规则：与 SeedCareRules 保持同口径（新建库全量；存量库跑 gradlew seedCareRules）
INSERT INTO lmn_care_tpl (code, name, memo, ward_scope, enabled, sort_no, create_time, create_by, create_name)
VALUES
	('FALL_CARE', '跌倒防护', '默认打标；其余措施归档弹窗勾选', '*', 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('BEDFALL_CARE', '坠床防护', '默认打标；其余措施可选', '*', 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('PI_CARE', '压疮防护', '默认打标；其余措施可选', '*', 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('TUBE_CARE', '导管防护', '默认打标；其余措施可选', '*', 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('RESTRAINT_CARE', '约束观察', '默认打标；其余措施可选', '*', 1, 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('VTE_CARE', 'VTE 预防', '默认打标；其余措施可选', '*', 1, 60, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('NUT_CARE', '营养风险随访', '默认打标；其余措施可选', '*', 1, 70, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('PAIN_CARE', '疼痛复评', '默认打标；复评为巡视措施', '*', 1, 80, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('ADMIT_CARE', '入院必评文书', '入院评估归档后默认派发必评文书任务', '*', 1, 90, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('SKIN_RESULT_CARE', '皮试结果', '皮试核对完成后推进床旁结果填报', '*', 1, 100, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');

INSERT INTO lmn_care_tpl_item (id, tpl_code, item_code, item_name, freq, exec_type, exec_ref, exec_action, auto_exec, exec_limit, evidence_reqs, enabled, sort_no, create_time, create_by, create_name)
VALUES
	('1111111111111111111111111111110a', 'FALL_CARE', 'TAG_FALL', '跌倒风险标', NULL, 'risk_tag', 'FALL', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111111', 'FALL_CARE', 'PATROL_FALL', '跌倒风险巡视', 'q2h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111112', 'FALL_CARE', 'USE_CANE', '使用拐杖/助行器', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111113', 'FALL_CARE', 'WHEELCHAIR', '轮椅协助活动', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111114', 'FALL_CARE', 'BED_RAIL', '床栏保护', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111115', 'FALL_CARE', 'NONSLIP_SHOES', '防滑鞋', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111116', 'FALL_CARE', 'CALL_BELL', '呼叫器置于伸手可及处', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 60, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111117', 'FALL_CARE', 'FALL_SIGN', '床头防跌倒警示标识', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 70, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111118', 'FALL_CARE', 'FAMILY_COMPANY', '家属陪伴', 'ST', 'patrol', NULL, NULL, 0, NULL, '[{"name":"落实说明","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]', 1, 80, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('11111111111111111111111111111119', 'FALL_CARE', 'HEALTH_EDU', '防跌倒健康教育', 'ST', 'patrol', NULL, NULL, 0, NULL, '[{"name":"落实说明","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]', 1, 90, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('2222222222222222222222222222220a', 'BEDFALL_CARE', 'TAG_BED_FALL', '坠床风险标', NULL, 'risk_tag', 'BED_FALL', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('22222222222222222222222222222201', 'BEDFALL_CARE', 'PATROL_BED', '坠床风险巡视', 'q2h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('22222222222222222222222222222202', 'BEDFALL_CARE', 'BED_RAIL', '床栏拉起', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('22222222222222222222222222222203', 'BEDFALL_CARE', 'LOW_BED', '低床位', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('22222222222222222222222222222204', 'BEDFALL_CARE', 'FLOOR_MAT', '床旁垫', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('22222222222222222222222222222205', 'BEDFALL_CARE', 'FAMILY_COMPANY', '陪护在床旁', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('22222222222222222222222222222206', 'BEDFALL_CARE', 'CALL_BELL', '呼叫器可达', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 60, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('22222222222222222222222222222207', 'BEDFALL_CARE', 'HEALTH_EDU', '防坠床宣教', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 70, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('3333333333333333333333333333330a', 'PI_CARE', 'TAG_PRESSURE', '压疮风险标', NULL, 'risk_tag', 'PRESSURE', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('33333333333333333333333333333301', 'PI_CARE', 'TURN', '定时翻身', 'q2h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('33333333333333333333333333333302', 'PI_CARE', 'SKIN_CHECK', '皮肤观察', 'q8h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('33333333333333333333333333333303', 'PI_CARE', 'PRESSURE_MAT', '减压床垫/敷料', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('33333333333333333333333333333304', 'PI_CARE', 'SKIN_CARE', '皮肤清洁保湿', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('33333333333333333333333333333305', 'PI_CARE', 'NUT_SUPPORT', '营养支持关注', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('33333333333333333333333333333306', 'PI_CARE', 'DEVICE_PAD', '器械受压部位衬垫', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 60, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('33333333333333333333333333333307', 'PI_CARE', 'HEALTH_EDU', '压疮预防宣教', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 70, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('4444444444444444444444444444440a', 'TUBE_CARE', 'TAG_PIPE', '导管风险标', NULL, 'risk_tag', 'PIPE', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('44444444444444444444444444444401', 'TUBE_CARE', 'PATROL_TUBE', '管路巡视', 'q2h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('44444444444444444444444444444402', 'TUBE_CARE', 'FIX_CHECK', '固定加固检查', 'q8h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('44444444444444444444444444444403', 'TUBE_CARE', 'LENGTH_MARK', '记录外露长度', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('44444444444444444444444444444404', 'TUBE_CARE', 'ID_MARK', '高危标识/班班交接', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('44444444444444444444444444444405', 'TUBE_CARE', 'HEALTH_EDU', '防拔管宣教', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('44444444444444444444444444444406', 'TUBE_CARE', 'HAND_PROTECT', '手部活动受限保护', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 60, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('5555555555555555555555555555550a', 'RESTRAINT_CARE', 'TAG_RESTRAINT', '约束风险标', NULL, 'risk_tag', 'RESTRAINT', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('55555555555555555555555555555501', 'RESTRAINT_CARE', 'SITE_OBS', '约束部位皮肤/循环观察', 'q2h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('55555555555555555555555555555502', 'RESTRAINT_CARE', 'NEED_REASSESS', '约束必要性再评估', 'q4h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('55555555555555555555555555555503', 'RESTRAINT_CARE', 'POSITION', '体位与舒适调整', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('55555555555555555555555555555504', 'RESTRAINT_CARE', 'FAMILY_INFORM', '约束告知复核', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('6666666666666666666666666666660a', 'VTE_CARE', 'TAG_VTE', 'VTE 风险标', NULL, 'risk_tag', 'VTE', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('66666666666666666666666666666601', 'VTE_CARE', 'BASIC_PREV', '基础预防（活动/饮水指导）', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('66666666666666666666666666666602', 'VTE_CARE', 'MECH_PREV', '机械预防落实检查', 'q8h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('66666666666666666666666666666603', 'VTE_CARE', 'DRUG_OBS', '抗凝用药观察', 'q8h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('66666666666666666666666666666604', 'VTE_CARE', 'LEG_OBS', '下肢肿胀/疼痛观察', 'q8h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('66666666666666666666666666666605', 'VTE_CARE', 'HEALTH_EDU', 'VTE 预防宣教', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('7777777777777777777777777777770a', 'NUT_CARE', 'TAG_NUTRITION', '营养风险标', NULL, 'risk_tag', 'NUTRITION', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('77777777777777777777777777777701', 'NUT_CARE', 'INTAKE_OBS', '进食/摄入观察', 'q8h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('77777777777777777777777777777702', 'NUT_CARE', 'WEIGHT_FOLLOW', '体重随访', 'q24h', 'patrol', NULL, NULL, 0, -1, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('77777777777777777777777777777703', 'NUT_CARE', 'DIET_GUIDE', '饮食指导', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('77777777777777777777777777777704', 'NUT_CARE', 'NUT_CONSULT', '营养会诊提醒', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('8888888888888888888888888888880a', 'PAIN_CARE', 'TAG_PAIN', '疼痛风险标', NULL, 'risk_tag', 'PAIN', 'set', 1, NULL, NULL, 1, 5, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('88888888888888888888888888888801', 'PAIN_CARE', 'REASSESS_PAIN', '疼痛复评', 'q30m', 'patrol', NULL, NULL, 0, -1, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('88888888888888888888888888888802', 'PAIN_CARE', 'NONDRUG', '非药物止痛措施', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('88888888888888888888888888888803', 'PAIN_CARE', 'NOTIFY_MD', '通知医师评估', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('88888888888888888888888888888804', 'PAIN_CARE', 'POSITION', '体位调整', 'ST', 'patrol', NULL, NULL, 0, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa01', 'ADMIT_CARE', 'SHEET_FALL', '跌倒评估', NULL, 'sheet', 'RISK_FALL', NULL, 1, NULL, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa02', 'ADMIT_CARE', 'SHEET_PI', '压疮评估', NULL, 'sheet', 'RISK_PI', NULL, 1, NULL, NULL, 1, 20, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa03', 'ADMIT_CARE', 'SHEET_PAIN', '疼痛评估', NULL, 'sheet', 'ASSESS_PAIN', NULL, 1, NULL, NULL, 1, 30, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa04', 'ADMIT_CARE', 'SHEET_NRS', '营养评估', NULL, 'sheet', 'ASSESS_NRS2002', NULL, 1, NULL, NULL, 1, 40, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa05', 'ADMIT_CARE', 'SHEET_VTE', 'VTE 评估', NULL, 'sheet', 'ASSESS_VTE', NULL, 1, NULL, NULL, 1, 50, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa06', 'ADMIT_CARE', 'SHEET_ADL', 'ADL 评估', NULL, 'sheet', 'ASSESS_ADL', NULL, 1, NULL, NULL, 1, 60, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('bbbbbbbbbbbbbbbbbbbbbbbbbbbbbb01', 'SKIN_RESULT_CARE', 'FILL_SKIN_RESULT', '填写皮试结果', NULL, 'sheet', 'SKIN_TEST', 'his_skin_result', 1, NULL, NULL, 1, 10, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');

-- branches_json：有序 if/else-if；双引号在 when 表达式内用 \" 转义（MySQL 字符串）
INSERT INTO lmn_care_rule (code, name, source_type, source_code, enabled, priority, ward_scope, branches_json, create_time, create_by, create_name)
VALUES
	('FALL', '跌倒风险→开停措施', 'SHEET', 'RISK_FALL', 1, 100, '*',
		'[{"when":"Item.LEVEL.Value in [\\"M\\", \\"H\\"]","then":[{"type":"applyTpl","tpl":"FALL_CARE","reason":"跌倒中高危"}]},{"when":"$exists(Item.LEVEL.Value) and $not(Item.LEVEL.Value in [\\"M\\", \\"H\\"])","then":[{"type":"stopTpl","tpl":"FALL_CARE","reason":"跌倒非中高危"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('BEDFALL', '坠床风险→开停措施', 'SHEET', 'RISK_BEDFALL', 1, 100, '*',
		'[{"when":"Item.LEVEL.Value in [\\"M\\", \\"H\\"]","then":[{"type":"applyTpl","tpl":"BEDFALL_CARE","reason":"坠床中高危"}]},{"when":"$exists(Item.LEVEL.Value) and $not(Item.LEVEL.Value in [\\"M\\", \\"H\\"])","then":[{"type":"stopTpl","tpl":"BEDFALL_CARE","reason":"坠床非中高危"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('PI', '压疮风险→开停措施', 'SHEET', 'RISK_PI', 1, 100, '*',
		'[{"when":"Item.LEVEL.Value in [\\"M\\", \\"H\\"]","then":[{"type":"applyTpl","tpl":"PI_CARE","reason":"压疮中高危"}]},{"when":"$exists(Item.LEVEL.Value) and $not(Item.LEVEL.Value in [\\"M\\", \\"H\\"])","then":[{"type":"stopTpl","tpl":"PI_CARE","reason":"压疮非中高危"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('TUBE', '导管风险→开停措施', 'SHEET', 'RISK_TUBE', 1, 100, '*',
		'[{"when":"Item.LEVEL.Value in [\\"M\\", \\"H\\"]","then":[{"type":"applyTpl","tpl":"TUBE_CARE","reason":"导管滑脱中高危"}]},{"when":"$exists(Item.LEVEL.Value) and $not(Item.LEVEL.Value in [\\"M\\", \\"H\\"])","then":[{"type":"stopTpl","tpl":"TUBE_CARE","reason":"导管非中高危"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('RESTRAINT', '约束→开停观察', 'SHEET', 'RISK_RESTRAINT', 1, 100, '*',
		'[{"when":"Item.REASSESS.Value = \\"Y\\"","then":[{"type":"applyTpl","tpl":"RESTRAINT_CARE","reason":"继续约束"}]},{"when":"Item.REASSESS.Value = \\"N\\"","then":[{"type":"stopTpl","tpl":"RESTRAINT_CARE","reason":"解除约束"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('VTE', 'VTE风险→开停措施', 'SHEET', 'ASSESS_VTE', 1, 100, '*',
		'[{"when":"Item.LEVEL.Value in [\\"M\\", \\"H\\"]","then":[{"type":"applyTpl","tpl":"VTE_CARE","reason":"VTE中高危"}]},{"when":"$exists(Item.LEVEL.Value) and $not(Item.LEVEL.Value in [\\"M\\", \\"H\\"])","then":[{"type":"stopTpl","tpl":"VTE_CARE","reason":"VTE非中高危"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('NUT', '营养风险→开停措施', 'SHEET', 'ASSESS_NRS2002', 1, 100, '*',
		'[{"when":"Item.LEVEL.Value = \\"Y\\"","then":[{"type":"applyTpl","tpl":"NUT_CARE","reason":"营养风险"}]},{"when":"Item.LEVEL.Value = \\"N\\"","then":[{"type":"stopTpl","tpl":"NUT_CARE","reason":"暂无营养风险"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('PAIN', '疼痛→开停复评', 'SHEET', 'ASSESS_PAIN', 1, 100, '*',
		'[{"when":"Item.LEVEL.Value in [\\"MOD\\", \\"SEVERE\\"]","then":[{"type":"applyTpl","tpl":"PAIN_CARE","reason":"中重度疼痛"}]},{"when":"$exists(Item.LEVEL.Value) and $not(Item.LEVEL.Value in [\\"MOD\\", \\"SEVERE\\"])","then":[{"type":"stopTpl","tpl":"PAIN_CARE","reason":"疼痛已缓解或轻度"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
	('ADMIT_FOLLOWUP', '入院评估归档→开必评文书包', 'SHEET', 'NQI_ADMISSION', 1, 100, '*',
		'[{"when":"true","then":[{"type":"applyTpl","tpl":"ADMIT_CARE","reason":"入院必评"}]}]',
		CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');

