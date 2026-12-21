-- 护理质控表 · MySQL 8。开发阶段先删后建。
-- 规范：质控业务表一律 lmn_qc_ 前缀（见 nurqctl/README.md）；不进病历 / 文书主存。

DROP TABLE IF EXISTS lmn_qc_kpi_value;
DROP TABLE IF EXISTS lmn_qc_kpi_period;
DROP TABLE IF EXISTS lmn_qc_kpi_target;
DROP TABLE IF EXISTS lmn_qc_kpi_indicator;
DROP TABLE IF EXISTS lmn_qc_risk_measure;
DROP TABLE IF EXISTS lmn_qc_risk_case;
DROP TABLE IF EXISTS lmn_qc_check_assignee_tpl_item;
DROP TABLE IF EXISTS lmn_qc_check_assignee_tpl;
DROP TABLE IF EXISTS lmn_qc_check_issue;
DROP TABLE IF EXISTS lmn_qc_check_score;
DROP TABLE IF EXISTS lmn_qc_check_record;
DROP TABLE IF EXISTS lmn_qc_check_plan;
DROP TABLE IF EXISTS lmn_qc_checklist_item;
DROP TABLE IF EXISTS lmn_qc_checklist;
DROP TABLE IF EXISTS lmn_qc_adverse_action;
DROP TABLE IF EXISTS lmn_qc_adverse_rca;
DROP TABLE IF EXISTS lmn_qc_adverse_event;

CREATE TABLE lmn_qc_adverse_event (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	event_no VARCHAR(32) NOT NULL COMMENT '事件单号，如 AE202610100001',
	event_type VARCHAR(32) NOT NULL COMMENT '类型码；合法值见元数据 ADVERSE_EVENT_TYPE',
	severity VARCHAR(8) NOT NULL COMMENT 'I/II/III/IV',
	occurrence_kind VARCHAR(16) NOT NULL COMMENT 'HAPPENED已发生/HAZARD隐患',
	status VARCHAR(16) NOT NULL COMMENT 'DRAFT/SUBMITTED待处理/RETURNED/ANALYZING/IMPROVING整改/CLOSED',
	occurred_at DATETIME NOT NULL COMMENT '发生时间',
	ward_code VARCHAR(64) NULL COMMENT '病区 code，数据范围过滤',
	dept_code VARCHAR(64) NULL COMMENT '科室 code',
	cure_no VARCHAR(64) NULL COMMENT '诊疗号，可选关联',
	patient_name VARCHAR(100) NULL COMMENT '患者姓名快照',
	bed_no VARCHAR(32) NULL COMMENT '床号快照',
	title VARCHAR(200) NOT NULL COMMENT '标题摘要',
	description VARCHAR(2000) NOT NULL COMMENT '经过描述',
	immediate_action VARCHAR(1000) NULL COMMENT '即时处置',
	review_comment VARCHAR(1000) NULL COMMENT '审核/退回意见',
	source_sheet_code VARCHAR(64) NULL COMMENT '来源发生报告文书码 AE_*',
	source_record_id VARCHAR(32) NULL COMMENT '来源 lmn_sheet_record.id；同单幂等',
	reporter_emp_no VARCHAR(64) NOT NULL COMMENT '上报人工号',
	reporter_name VARCHAR(100) NOT NULL COMMENT '上报人姓名',
	reviewer_emp_no VARCHAR(64) NULL COMMENT '当前处理人工号',
	reviewer_name VARCHAR(100) NULL COMMENT '当前处理人姓名',
	submitted_at DATETIME NULL COMMENT '首次提交时间',
	closed_at DATETIME NULL COMMENT '关闭时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_adverse_event PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_adverse_event_no UNIQUE (event_no),
	CONSTRAINT uk_lmn_qc_adverse_event_source UNIQUE (source_record_id),
	CONSTRAINT ck_lmn_qc_adverse_event_type CHECK (CHAR_LENGTH(TRIM(event_type)) > 0),
	CONSTRAINT ck_lmn_qc_adverse_event_severity CHECK (severity IN ('I', 'II', 'III', 'IV')),
	CONSTRAINT ck_lmn_qc_adverse_event_kind CHECK (occurrence_kind IN ('HAPPENED', 'HAZARD')),
	CONSTRAINT ck_lmn_qc_adverse_event_status CHECK (status IN (
		'DRAFT', 'SUBMITTED', 'RETURNED', 'ANALYZING', 'IMPROVING', 'CLOSED'
	))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='护理不良事件（质控台账，非病历）';

CREATE INDEX idx_lmn_qc_adverse_event_status ON lmn_qc_adverse_event (status, occurred_at);
CREATE INDEX idx_lmn_qc_adverse_event_ward ON lmn_qc_adverse_event (ward_code, occurred_at);
CREATE INDEX idx_lmn_qc_adverse_event_dept ON lmn_qc_adverse_event (dept_code, occurred_at);
CREATE INDEX idx_lmn_qc_adverse_event_kind ON lmn_qc_adverse_event (occurrence_kind, occurred_at);
CREATE INDEX idx_lmn_qc_adverse_event_source_sheet ON lmn_qc_adverse_event (source_sheet_code);

-- 分析与 RCA（1 事件 ≤1 行）
-- fishbone_json：分类码→因素数组；分类清单见系统配置分组 QC_CATEGORY（一行一个分类）
-- 例 {"people":["…"],"machine":[]}
CREATE TABLE lmn_qc_adverse_rca (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	event_id BIGINT NOT NULL COMMENT 'lmn_qc_adverse_event.id',
	review_summary VARCHAR(2000) NULL COMMENT '经过复核/损害评估',
	direct_cause VARCHAR(2000) NULL COMMENT '直接原因',
	root_cause VARCHAR(2000) NULL COMMENT '根本原因',
	fishbone_json TEXT NULL COMMENT '鱼骨因素 JSON（分类码→文案数组；分类由 QC_CATEGORY）',
	responsibility VARCHAR(32) NULL COMMENT 'WARD/PROCESS/PERSON/MIXED',
	finalized TINYINT NOT NULL DEFAULT 0 COMMENT '1=已定稿',
	analyst_emp_no VARCHAR(64) NULL COMMENT '分析人工号',
	analyst_name VARCHAR(100) NULL COMMENT '分析人姓名',
	analyzed_at DATETIME NULL COMMENT '定稿时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_adverse_rca PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_adverse_rca_event UNIQUE (event_id),
	CONSTRAINT ck_lmn_qc_adverse_rca_resp CHECK (
		responsibility IS NULL OR responsibility IN ('WARD', 'PROCESS', 'PERSON', 'MIXED')
	),
	CONSTRAINT ck_lmn_qc_adverse_rca_final CHECK (finalized IN (0, 1)),
	CONSTRAINT fk_lmn_qc_adverse_rca_event FOREIGN KEY (event_id)
		REFERENCES lmn_qc_adverse_event (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='不良事件分析与RCA';

-- 整改措施 + 效果追踪（1 事件 N 行）
CREATE TABLE lmn_qc_adverse_action (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	event_id BIGINT NOT NULL COMMENT 'lmn_qc_adverse_event.id',
	content VARCHAR(1000) NOT NULL COMMENT '措施内容',
	owner_emp_no VARCHAR(64) NULL COMMENT '责任人工号',
	owner_name VARCHAR(100) NULL COMMENT '责任人姓名',
	due_date DATE NULL COMMENT '计划完成日',
	evidence_forms MEDIUMTEXT NULL COMMENT '证据子措施 JSON：[{key,name,config,data}]，可多份',
	status TINYINT NOT NULL DEFAULT -1 COMMENT '结论码(WorkStatus)：-1 未完成 / 1 已完成 / 2 已取消',
	done_at DATETIME NULL COMMENT '完成时间',
	followup_result VARCHAR(16) NULL COMMENT 'EFFECTIVE/PARTIAL/INEFFECTIVE',
	followup_note VARCHAR(1000) NULL COMMENT '追踪意见',
	followup_emp_no VARCHAR(64) NULL COMMENT '追踪人工号',
	followup_name VARCHAR(100) NULL COMMENT '追踪人姓名',
	followup_at DATETIME NULL COMMENT '追踪时间',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_adverse_action PRIMARY KEY (id),
	CONSTRAINT ck_lmn_qc_adverse_action_status CHECK (status IN (-1, 1, 2)),
	CONSTRAINT ck_lmn_qc_adverse_action_follow CHECK (
		followup_result IS NULL OR followup_result IN ('EFFECTIVE', 'PARTIAL', 'INEFFECTIVE')
	),
	CONSTRAINT fk_lmn_qc_adverse_action_event FOREIGN KEY (event_id)
		REFERENCES lmn_qc_adverse_event (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='不良事件整改措施与追踪';

CREATE INDEX idx_lmn_qc_adverse_action_event ON lmn_qc_adverse_action (event_id, sort_order, id);

-- ---------------------------------------------------------------------------
-- 质控检查：检查表 → 计划 → 执行打分 / 问题（质量提升竖切）
-- ---------------------------------------------------------------------------

CREATE TABLE lmn_qc_checklist (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	code VARCHAR(32) NOT NULL COMMENT '检查表编码，如 CL_WARD_WEEK',
	name VARCHAR(200) NOT NULL COMMENT '检查表名称',
	mode VARCHAR(16) NOT NULL COMMENT 'INSPECT检查/SELF自查/MIXED检查与自查',
	standard_ref VARCHAR(200) NULL COMMENT '标准/制度文号锚点',
	description VARCHAR(1000) NULL COMMENT '说明',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1=启用',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_checklist PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_checklist_code UNIQUE (code),
	CONSTRAINT ck_lmn_qc_checklist_mode CHECK (mode IN ('INSPECT', 'SELF', 'MIXED')),
	CONSTRAINT ck_lmn_qc_checklist_en CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查表模板';

CREATE INDEX idx_lmn_qc_checklist_mode ON lmn_qc_checklist (mode, enabled);

CREATE TABLE lmn_qc_checklist_item (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	checklist_id BIGINT NOT NULL COMMENT 'lmn_qc_checklist.id',
	content VARCHAR(500) NOT NULL COMMENT '检查条目',
	item_role VARCHAR(16) NOT NULL DEFAULT 'INSPECT' COMMENT 'INSPECT检查项/SELF自查项；纯模式表由服务端按 mode 对齐',
	max_score INT NOT NULL DEFAULT 1 COMMENT '满分（PASS 计满分，FAIL=0，NA 不计）；自查项可为 0',
	required TINYINT NOT NULL DEFAULT 1 COMMENT '1=提交时必须打分（自查项可仅交证据）',
	evidence_reqs MEDIUMTEXT NULL COMMENT '证据要求 JSON：[{name,requireNote,requirePhoto,requireVideo,requireFile}]，可空表示无需证据',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_checklist_item PRIMARY KEY (id),
	CONSTRAINT ck_lmn_qc_checklist_item_score CHECK (max_score >= 0 AND max_score <= 100),
	CONSTRAINT ck_lmn_qc_checklist_item_req CHECK (required IN (0, 1)),
	CONSTRAINT ck_lmn_qc_checklist_item_role CHECK (item_role IN ('INSPECT', 'SELF')),
	CONSTRAINT fk_lmn_qc_checklist_item_cl FOREIGN KEY (checklist_id)
		REFERENCES lmn_qc_checklist (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查表条目（可挂证据要求；混合表按 item_role 分检查/自查）';

CREATE INDEX idx_lmn_qc_checklist_item_cl ON lmn_qc_checklist_item (checklist_id, sort_order, id);

CREATE TABLE lmn_qc_check_plan (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	plan_no VARCHAR(32) NOT NULL COMMENT '计划单号，如 CP202610150001',
	batch_no VARCHAR(32) NULL COMMENT '下发批次号，同批多病区共享，如 CB202610200001',
	checklist_id BIGINT NOT NULL COMMENT 'lmn_qc_checklist.id',
	title VARCHAR(200) NOT NULL COMMENT '计划标题',
	ward_code VARCHAR(64) NULL COMMENT '检查病区',
	dept_code VARCHAR(64) NULL COMMENT '检查科室',
	planned_date DATE NOT NULL COMMENT '计划检查日',
	assignee_emp_no VARCHAR(64) NULL COMMENT '执行人工号',
	assignee_name VARCHAR(100) NULL COMMENT '执行人姓名',
	status VARCHAR(16) NOT NULL COMMENT 'PLANNED/IN_PROGRESS/DONE/IMPROVING/CLOSED/CANCELLED',
	remark VARCHAR(1000) NULL COMMENT '备注',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_check_plan PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_check_plan_no UNIQUE (plan_no),
	CONSTRAINT ck_lmn_qc_check_plan_st CHECK (status IN (
		'PLANNED', 'IN_PROGRESS', 'DONE', 'IMPROVING', 'CLOSED', 'CANCELLED'
	)),
	CONSTRAINT fk_lmn_qc_check_plan_cl FOREIGN KEY (checklist_id)
		REFERENCES lmn_qc_checklist (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查计划';

CREATE INDEX idx_lmn_qc_check_plan_st ON lmn_qc_check_plan (status, planned_date);
CREATE INDEX idx_lmn_qc_check_plan_ward ON lmn_qc_check_plan (ward_code, planned_date);
CREATE INDEX idx_lmn_qc_check_plan_cl ON lmn_qc_check_plan (checklist_id);
CREATE INDEX idx_lmn_qc_check_plan_batch ON lmn_qc_check_plan (batch_no, planned_date);

CREATE TABLE lmn_qc_check_record (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	plan_id BIGINT NOT NULL COMMENT 'lmn_qc_check_plan.id',
	checklist_id BIGINT NOT NULL COMMENT '检查时所用检查表',
	status VARCHAR(16) NOT NULL COMMENT 'DRAFT/SUBMITTED',
	score_got INT NOT NULL DEFAULT 0 COMMENT '得分（不含 NA）',
	score_max INT NOT NULL DEFAULT 0 COMMENT '满分（不含 NA）',
	summary VARCHAR(2000) NULL COMMENT '执行小结',
	checker_emp_no VARCHAR(64) NULL COMMENT '实际检查人工号',
	checker_name VARCHAR(100) NULL COMMENT '实际检查人姓名',
	checked_at DATETIME NULL COMMENT '提交完成时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_check_record PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_check_record_plan UNIQUE (plan_id),
	CONSTRAINT ck_lmn_qc_check_record_st CHECK (status IN ('DRAFT', 'SUBMITTED')),
	CONSTRAINT fk_lmn_qc_check_record_plan FOREIGN KEY (plan_id)
		REFERENCES lmn_qc_check_plan (id) ON DELETE CASCADE,
	CONSTRAINT fk_lmn_qc_check_record_cl FOREIGN KEY (checklist_id)
		REFERENCES lmn_qc_checklist (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查执行记录';

CREATE TABLE lmn_qc_check_score (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	record_id BIGINT NOT NULL COMMENT 'lmn_qc_check_record.id',
	item_id BIGINT NOT NULL COMMENT 'lmn_qc_checklist_item.id',
	result VARCHAR(8) NULL COMMENT 'PASS/FAIL/NA；空=未打分',
	score INT NOT NULL DEFAULT 0 COMMENT '本项得分',
	remark VARCHAR(500) NULL COMMENT '条目备注',
	evidence_forms MEDIUMTEXT NULL COMMENT '本条目证据 JSON：[{key,name,config,data,status}]，自模板 evidence_reqs 生成',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_check_score PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_check_score_item UNIQUE (record_id, item_id),
	CONSTRAINT ck_lmn_qc_check_score_res CHECK (
		result IS NULL OR result IN ('PASS', 'FAIL', 'NA')
	),
	CONSTRAINT fk_lmn_qc_check_score_rec FOREIGN KEY (record_id)
		REFERENCES lmn_qc_check_record (id) ON DELETE CASCADE,
	CONSTRAINT fk_lmn_qc_check_score_item FOREIGN KEY (item_id)
		REFERENCES lmn_qc_checklist_item (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查条目得分与证据';

CREATE INDEX idx_lmn_qc_check_score_rec ON lmn_qc_check_score (record_id, item_id);

CREATE TABLE lmn_qc_check_issue (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	record_id BIGINT NOT NULL COMMENT 'lmn_qc_check_record.id',
	item_id BIGINT NULL COMMENT '关联条目，可空',
	item_content VARCHAR(500) NULL COMMENT '条目快照',
	description VARCHAR(1000) NOT NULL COMMENT '问题描述',
	severity VARCHAR(16) NOT NULL DEFAULT 'MINOR' COMMENT 'MINOR/MAJOR/CRITICAL',
	owner_emp_no VARCHAR(64) NULL COMMENT '整改责任人工号',
	owner_name VARCHAR(100) NULL COMMENT '整改责任人姓名',
	due_date DATE NULL COMMENT '计划完成日',
	cure_no VARCHAR(64) NULL COMMENT '可选关联就诊号（展示用；任务不依赖）',
	evidence_forms MEDIUMTEXT NULL COMMENT '整改证据 JSON：[{key,name,config,data,status}]，可多份；无文书',
	status TINYINT NOT NULL DEFAULT -1 COMMENT '结论码(WorkStatus)：-1 待整改 / 1 已完成 / 2 已取消',
	done_note VARCHAR(1000) NULL COMMENT '完成说明',
	done_at DATETIME NULL COMMENT '完成时间',
	done_by VARCHAR(64) NULL COMMENT '完成人工号',
	done_name VARCHAR(100) NULL COMMENT '完成人姓名',
	followup_result VARCHAR(16) NULL COMMENT 'EFFECTIVE/INEFFECTIVE',
	followup_note VARCHAR(1000) NULL COMMENT '追踪意见；无效时为打回原因',
	followup_emp_no VARCHAR(64) NULL COMMENT '追踪人工号',
	followup_name VARCHAR(100) NULL COMMENT '追踪人姓名',
	followup_at DATETIME NULL COMMENT '追踪时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_check_issue PRIMARY KEY (id),
	CONSTRAINT ck_lmn_qc_check_issue_sev CHECK (severity IN ('MINOR', 'MAJOR', 'CRITICAL')),
	CONSTRAINT ck_lmn_qc_check_issue_st CHECK (status IN (-1, 1, 2)),
	CONSTRAINT ck_lmn_qc_check_issue_fu CHECK (
		followup_result IS NULL OR followup_result IN ('EFFECTIVE', 'INEFFECTIVE')
	),
	CONSTRAINT fk_lmn_qc_check_issue_rec FOREIGN KEY (record_id)
		REFERENCES lmn_qc_check_record (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查问题与整改（仅证据，同步护理任务）';

CREATE INDEX idx_lmn_qc_check_issue_rec ON lmn_qc_check_issue (record_id, id);
CREATE INDEX idx_lmn_qc_check_issue_owner ON lmn_qc_check_issue (owner_emp_no, status);

-- ---------------------------------------------------------------------------
-- 检查计划：病区+执行人模板（新建计划套用，不绑检查表/计划日）
-- ---------------------------------------------------------------------------

CREATE TABLE lmn_qc_check_assignee_tpl (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	name VARCHAR(100) NOT NULL COMMENT '模板名称',
	remark VARCHAR(500) NULL COMMENT '备注',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_check_assignee_tpl PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_check_assignee_tpl_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查病区执行人模板';

CREATE TABLE lmn_qc_check_assignee_tpl_item (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	tpl_id BIGINT NOT NULL COMMENT 'lmn_qc_check_assignee_tpl.id',
	ward_code VARCHAR(64) NOT NULL COMMENT '病区 code',
	assignee_emp_no VARCHAR(64) NOT NULL COMMENT '执行人工号',
	assignee_name VARCHAR(100) NOT NULL COMMENT '执行人姓名',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	CONSTRAINT pk_lmn_qc_check_assignee_tpl_item PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_check_assignee_tpl_ward UNIQUE (tpl_id, ward_code),
	CONSTRAINT fk_lmn_qc_check_assignee_tpl_item FOREIGN KEY (tpl_id)
		REFERENCES lmn_qc_check_assignee_tpl (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质控检查病区执行人模板明细';

CREATE INDEX idx_lmn_qc_check_assignee_tpl_item_tpl ON lmn_qc_check_assignee_tpl_item (tpl_id, sort_order, id);

-- ---------------------------------------------------------------------------
-- 高危风险：认定 → 在监（措施→护理任务）→ 转归（护理↔质控闭环）
-- 风险码对齐元数据 RISK_TAG（reserved2=QC 可入册；跌倒/压疮/导管等对齐 NQI-06~09）
-- ---------------------------------------------------------------------------

CREATE TABLE lmn_qc_risk_case (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	case_no VARCHAR(32) NOT NULL COMMENT '个案单号，如 RK202610160001',
	risk_code VARCHAR(32) NOT NULL COMMENT 'FALL/BED_FALL/PRESSURE/PIPE/RESTRAINT/VTE/…',
	risk_name VARCHAR(64) NULL COMMENT '风险名称快照',
	risk_level VARCHAR(16) NOT NULL COMMENT 'HIGH/MEDIUM',
	status VARCHAR(16) NOT NULL COMMENT 'ACTIVE在监/CLEARED转归/CANCELLED取消',
	source VARCHAR(16) NOT NULL COMMENT 'RULE规则打标/MANUAL手工认定/ASSESS评估',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号；软关联 lmn_visit.cure_no，姓名/床号读时联查不落镜像',
	visit_id BIGINT NULL COMMENT 'lmn_visit.id 可选',
	ward_code VARCHAR(64) NULL COMMENT '病区（范围过滤；转科随就诊更新）',
	dept_code VARCHAR(64) NULL COMMENT '科室（范围过滤；转科随就诊更新）',
	owner_emp_no VARCHAR(64) NULL COMMENT '责任护工号',
	owner_name VARCHAR(100) NULL COMMENT '责任护姓名',
	enrolled_at DATETIME NOT NULL COMMENT '认定时间',
	latest_assess_record_id CHAR(32) NULL COMMENT '当前展示批次：来源评估文书记录 ID',
	latest_assess_at DATETIME(6) NULL COMMENT '当前展示批次：评估记录时间，缺省用归档时间',
	latest_assess_submitted_at DATETIME(6) NULL COMMENT '当前展示批次：评估提交时间，用于同秒评估排序',
	cleared_at DATETIME NULL COMMENT '转归时间',
	clear_reason VARCHAR(32) NULL COMMENT 'REASSESS_LOW/DISCHARGE/TRANSFER/MANUAL/OTHER',
	clear_note VARCHAR(1000) NULL COMMENT '转归说明',
	remark VARCHAR(1000) NULL COMMENT '备注',
	active_key VARCHAR(160) NULL COMMENT 'ACTIVE 时=cureNo#RISK_CODE，转归/取消置空；防并发双开',
	reopen_count INT NOT NULL DEFAULT 0 COMMENT '转归后再入监次数；首次入册为 0',
	last_reopened_at DATETIME NULL COMMENT '最近一次再入监时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_risk_case PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_risk_case_no UNIQUE (case_no),
	CONSTRAINT uk_lmn_qc_risk_case_active UNIQUE (active_key),
	CONSTRAINT ck_lmn_qc_risk_case_lv CHECK (risk_level IN ('HIGH', 'MEDIUM')),
	CONSTRAINT ck_lmn_qc_risk_case_st CHECK (status IN ('ACTIVE', 'CLEARED', 'CANCELLED')),
	CONSTRAINT ck_lmn_qc_risk_case_src CHECK (source IN ('RULE', 'MANUAL', 'ASSESS')),
	CONSTRAINT ck_lmn_qc_risk_case_clr CHECK (
		clear_reason IS NULL OR clear_reason IN (
			'REASSESS_LOW', 'DISCHARGE', 'TRANSFER', 'MANUAL', 'OTHER'
		)
	)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='高危风险个案（质控台账：认定/在监/转归）';

CREATE INDEX idx_lmn_qc_risk_case_st ON lmn_qc_risk_case (status, enrolled_at);
CREATE INDEX idx_lmn_qc_risk_case_ward ON lmn_qc_risk_case (ward_code, status);
CREATE INDEX idx_lmn_qc_risk_case_cure ON lmn_qc_risk_case (cure_no, risk_code, status);
CREATE INDEX idx_lmn_qc_risk_case_owner ON lmn_qc_risk_case (owner_emp_no, status);

CREATE TABLE lmn_qc_risk_measure (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	case_id BIGINT NOT NULL COMMENT 'lmn_qc_risk_case.id',
	content VARCHAR(1000) NOT NULL COMMENT '防护/复评措施',
	source VARCHAR(16) NOT NULL DEFAULT 'CUSTOM' COMMENT 'CUSTOM自定义一次性/CARE_TPL引用护理模板项',
	tpl_code VARCHAR(64) NULL COMMENT '来源 care_tpl.code',
	item_code VARCHAR(64) NULL COMMENT '来源 care_tpl_item.item_code',
	care_item_id CHAR(32) NULL COMMENT 'CARE_TPL 关联的 lmn_care_item.id；停开不复活旧待办',
	freq VARCHAR(32) NULL COMMENT '频次快照；CUSTOM 须空或 ST；定时项走护理计划不落 OPEN',
	source_record_id CHAR(32) NULL COMMENT '来源评估文书记录 ID',
	owner_emp_no VARCHAR(64) NULL COMMENT '责任人工号',
	owner_name VARCHAR(100) NULL COMMENT '责任人姓名',
	due_date DATE NULL COMMENT '计划完成日（仅一次性待办）',
	status TINYINT NOT NULL DEFAULT -1 COMMENT '结论码(WorkStatus)：-1 待完成 / 1 已完成 / 2 已取消',
	done_note VARCHAR(1000) NULL COMMENT '完成说明（遗留；交证走 evidence_forms）',
	evidence_forms MEDIUMTEXT NULL COMMENT '完成证据 JSON：[{key,name,config,data,status}]；空=无需交证；CARE_TPL 自模板 evidence_reqs 快照',
	done_at DATETIME NULL COMMENT '完成时间',
	done_by VARCHAR(64) NULL COMMENT '完成人工号',
	done_name VARCHAR(100) NULL COMMENT '完成人姓名',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_risk_measure PRIMARY KEY (id),
	CONSTRAINT ck_lmn_qc_risk_measure_st CHECK (status IN (-1, 1, 2)),
	CONSTRAINT ck_lmn_qc_risk_measure_src CHECK (source IN ('CUSTOM', 'CARE_TPL')),
	CONSTRAINT fk_lmn_qc_risk_measure_case FOREIGN KEY (case_id)
		REFERENCES lmn_qc_risk_case (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='高危加码措施：自定义一次性或引用护理模板；定时巡视开到护理计划';

CREATE INDEX idx_lmn_qc_risk_measure_case ON lmn_qc_risk_measure (case_id, sort_order, id);
CREATE INDEX idx_lmn_qc_risk_measure_batch ON lmn_qc_risk_measure (case_id, source, source_record_id, status);
CREATE INDEX idx_lmn_qc_risk_measure_owner ON lmn_qc_risk_measure (owner_emp_no, status);
CREATE INDEX idx_lmn_qc_risk_measure_tpl ON lmn_qc_risk_measure (case_id, tpl_code, item_code);

-- ---------------------------------------------------------------------------
-- 质量敏感指标：配置表 + calc_proc 过程抽分子分母 + Java 算率告警
-- 时间窗由服务端外控（默认自然月 Asia/Shanghai [月初,下月初)），过程只吃 ward+from/to
-- ---------------------------------------------------------------------------

CREATE TABLE lmn_qc_kpi_indicator (
	code VARCHAR(32) NOT NULL COMMENT '指标码 NQI_07A/…',
	name VARCHAR(100) NOT NULL COMMENT '显示名',
	unit_code VARCHAR(16) NOT NULL COMMENT 'PER_MILL/PERCENT/COUNT（落库快照与前端）',
	unit_label VARCHAR(16) NOT NULL COMMENT '‰/%/件',
	multiplier DECIMAL(12,4) NOT NULL COMMENT '率换算倍率：1000/100/1',
	rate_scale INT NOT NULL DEFAULT 6 COMMENT '率小数位',
	direction VARCHAR(8) NOT NULL DEFAULT 'DOWN' COMMENT 'DOWN越低越好/UP越高越好',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1=启用参与核算',
	sort_order INT NOT NULL DEFAULT 100 COMMENT '列表排序',
	description VARCHAR(1000) NULL COMMENT '口径说明（写入 value.note 默认）',
	calc_proc VARCHAR(64) NOT NULL DEFAULT 'usp_qc_kpi_calc' COMMENT '核算存储过程（契约：ward,from,to→indicator_code/numerator/denominator）',
	formula_rev INT NOT NULL DEFAULT 1 COMMENT '定义版本（改过程或配置后可 bump）',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_kpi_indicator PRIMARY KEY (code),
	CONSTRAINT ck_lmn_qc_kpi_ind_unit CHECK (unit_code IN ('PER_MILL', 'PERCENT', 'COUNT')),
	CONSTRAINT ck_lmn_qc_kpi_ind_dir CHECK (direction IN ('DOWN', 'UP')),
	CONSTRAINT ck_lmn_qc_kpi_ind_en CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质量指标定义（核算口径在 calc_proc）';

CREATE TABLE lmn_qc_kpi_target (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	indicator_code VARCHAR(32) NOT NULL COMMENT 'NQI_07A/NQI_08/…',
	ward_code VARCHAR(64) NULL COMMENT '空=全院默认目标',
	target_value DECIMAL(12,4) NOT NULL COMMENT '目标阈值（与指标单位一致）',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1=启用',
	remark VARCHAR(500) NULL COMMENT '说明',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_kpi_target PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_kpi_target UNIQUE (indicator_code, ward_code),
	CONSTRAINT ck_lmn_qc_kpi_target_en CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质量指标目标值（院配）';

CREATE TABLE lmn_qc_kpi_period (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	period_type VARCHAR(16) NOT NULL COMMENT 'WEEK周/MONTH月/QUARTER季/YEAR年',
	period_key VARCHAR(16) NOT NULL COMMENT '周YYYY-Www/月YYYY-MM/季YYYY-Qn/年YYYY',
	range_from DATE NOT NULL COMMENT '核算半开区间起点[from,to)',
	range_to DATE NOT NULL COMMENT '核算半开区间终点（不含）',
	ward_code VARCHAR(64) NOT NULL COMMENT '病区',
	ward_name VARCHAR(100) NULL COMMENT '病区名称快照',
	status VARCHAR(16) NOT NULL COMMENT 'DRAFT草稿/CONFIRMED已确认',
	indicator_codes VARCHAR(2000) NOT NULL COMMENT '本周期核算指标码 JSON 数组',
	facts_json MEDIUMTEXT NULL COMMENT '最近一次核算过程结果快照（JSON 数组）',
	remark VARCHAR(1000) NULL COMMENT '备注',
	confirmed_at DATETIME NULL COMMENT '确认时间',
	confirmed_by VARCHAR(64) NULL COMMENT '确认人工号',
	confirmed_name VARCHAR(100) NULL COMMENT '确认人姓名',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_kpi_period PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_kpi_period UNIQUE (period_type, period_key, ward_code),
	CONSTRAINT ck_lmn_qc_kpi_period_st CHECK (status IN ('DRAFT', 'CONFIRMED')),
	CONSTRAINT ck_lmn_qc_kpi_period_type CHECK (period_type IN ('WEEK', 'MONTH', 'QUARTER', 'YEAR'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质量指标统计周期（病区×粒度×键）';

CREATE INDEX idx_lmn_qc_kpi_period_key ON lmn_qc_kpi_period (period_type, period_key, status);
CREATE INDEX idx_lmn_qc_kpi_period_range ON lmn_qc_kpi_period (range_from, status);

CREATE TABLE lmn_qc_kpi_value (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	period_id BIGINT NOT NULL COMMENT 'lmn_qc_kpi_period.id',
	indicator_code VARCHAR(32) NOT NULL COMMENT '指标码',
	indicator_name VARCHAR(100) NOT NULL COMMENT '指标名称快照',
	numerator DECIMAL(14,4) NOT NULL DEFAULT 0 COMMENT '分子（确认值）',
	denominator DECIMAL(14,4) NOT NULL DEFAULT 0 COMMENT '分母（确认值）',
	rate DECIMAL(14,6) NULL COMMENT '率值（按 multiplier 换算后）',
	unit VARCHAR(16) NOT NULL COMMENT 'PER_MILL‰/PERCENT%/COUNT件数',
	source VARCHAR(16) NOT NULL COMMENT 'AUTO/MANUAL/MIXED',
	auto_numerator DECIMAL(14,4) NULL COMMENT '系统核算分子',
	auto_denominator DECIMAL(14,4) NULL COMMENT '系统核算分母',
	target_value DECIMAL(12,4) NULL COMMENT '确认时目标快照',
	alert TINYINT NOT NULL DEFAULT 0 COMMENT '1=超目标',
	calc_status VARCHAR(16) NOT NULL DEFAULT 'OK' COMMENT 'OK/FAILED/NO_DENOM',
	error_message VARCHAR(500) NULL COMMENT 'FAILED 时错误摘要',
	formula_rev INT NULL COMMENT '核算时公式版本',
	note VARCHAR(1000) NULL COMMENT '口径/调整说明',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_qc_kpi_value PRIMARY KEY (id),
	CONSTRAINT uk_lmn_qc_kpi_value UNIQUE (period_id, indicator_code),
	CONSTRAINT ck_lmn_qc_kpi_value_src CHECK (source IN ('AUTO', 'MANUAL', 'MIXED')),
	CONSTRAINT ck_lmn_qc_kpi_value_unit CHECK (unit IN ('PER_MILL', 'PERCENT', 'COUNT')),
	CONSTRAINT ck_lmn_qc_kpi_value_alert CHECK (alert IN (0, 1)),
	CONSTRAINT ck_lmn_qc_kpi_value_calc CHECK (calc_status IN ('OK', 'FAILED', 'NO_DENOM')),
	CONSTRAINT fk_lmn_qc_kpi_value_period FOREIGN KEY (period_id)
		REFERENCES lmn_qc_kpi_period (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='质量指标核算值';

CREATE INDEX idx_lmn_qc_kpi_value_alert ON lmn_qc_kpi_value (alert, period_id);

-- 默认五指标（核算口径在 calc_proc；过程未返回的启用指标由服务端记 FAILED）
INSERT INTO lmn_qc_kpi_indicator (
	code, name, unit_code, unit_label, multiplier, rate_scale, direction, enabled, sort_order,
	description, calc_proc, formula_rev,
	create_time, create_by, create_name
) VALUES
(
	'NQI_07A', '跌倒发生率', 'PER_MILL', '‰', 1000, 6, 'DOWN', 1, 10,
	'跌倒已发生不良事件例次 ÷ 实际占用床日 ×1000‰（口径在 usp_qc_kpi_calc）',
	'usp_qc_kpi_calc', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
),
(
	'NQI_08', '院内压疮发生率', 'PERCENT', '%', 100, 6, 'DOWN', 1, 20,
	'压疮已发生例数 ÷（期初在院+新入院）×100%（口径在 usp_qc_kpi_calc）',
	'usp_qc_kpi_calc', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
),
(
	'NQI_06', '身体约束率', 'PERCENT', '%', 100, 6, 'DOWN', 1, 30,
	'RESTRAINT 在监人日 ÷ 占用床日 ×100%（口径在 usp_qc_kpi_calc）',
	'usp_qc_kpi_calc', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
),
(
	'NQI_09', '非计划拔管率', 'PER_MILL', '‰', 1000, 6, 'DOWN', 1, 40,
	'非计划拔管例次 ÷ 占用床日 ×1000‰（口径在 usp_qc_kpi_calc）',
	'usp_qc_kpi_calc', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
),
(
	'NQI_AE', '已发生不良事件件数', 'COUNT', '件', 1, 0, 'DOWN', 1, 50,
	'已发生且非草稿/退回不良事件件数（口径在 usp_qc_kpi_calc）',
	'usp_qc_kpi_calc', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
);

-- 默认全院目标（越低越好；COUNT 目标表示关注阈值）
INSERT INTO lmn_qc_kpi_target (
	indicator_code, ward_code, target_value, enabled, remark,
	create_time, create_by, create_name
) VALUES
('NQI_07A', NULL, 0.5000, 1, '跌倒发生率‰ 院内参考目标（可改）', CURRENT_TIMESTAMP, 'SYSTEM', '系统'),
('NQI_08', NULL, 0.0500, 1, '院内2期+压疮发生率% 院内参考目标', CURRENT_TIMESTAMP, 'SYSTEM', '系统'),
('NQI_06', NULL, 5.0000, 1, '身体约束率% 院内参考目标', CURRENT_TIMESTAMP, 'SYSTEM', '系统'),
('NQI_09', NULL, 1.0000, 1, '非计划拔管率‰ 分母=导管留置日（PIPE 个案在册区间 ∪ RISK_TUBE 导管评估首末评估日，按患者合并；无任何导管记录时分母为 0，结果不参与告警）', CURRENT_TIMESTAMP, 'SYSTEM', '系统'),
('NQI_AE', NULL, 0.0000, 1, '已发生不良事件件数；目标0表示有即关注', CURRENT_TIMESTAMP, 'SYSTEM', '系统');

-- 演示用检查表（重建库后可用）
INSERT INTO lmn_qc_checklist (
	code, name, mode, standard_ref, description, enabled,
	create_time, create_by, create_name
) VALUES
(
	'CL_WARD_WEEK', '病区护理质量周自查', 'SELF', '院内护理质控制度',
	'科室每周自查：文书、基础护理、分级护理要点。', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
),
(
	'CL_HAND_HYGIENE', '手卫生专项检查', 'INSPECT', 'WS/T 313—2019',
	'手卫生依从与正确性抽查。', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
),
(
	'CL_WARD_MIXED', '病区护理质量综合检查', 'MIXED', '院内护理质控制度',
	'检查与自查混合：质控现场检查项由检查人交证打分；自查项由病区责任人在护理端交证后，质控再打分。', 1,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
);

INSERT INTO lmn_qc_checklist_item (
	checklist_id, content, item_role, max_score, required, evidence_reqs, sort_order,
	create_time, create_by, create_name
)
SELECT c.id, x.content, x.item_role, x.max_score, x.required, x.evidence_reqs, x.sort_order,
	CURRENT_TIMESTAMP, 'SYSTEM', '系统'
FROM lmn_qc_checklist c
JOIN (
	SELECT 'CL_WARD_WEEK' AS code, '护理文书书写规范、及时、完整' AS content, 'SELF' AS item_role,
		2 AS max_score, 1 AS required,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]' AS evidence_reqs, 10 AS sort_order
	UNION ALL SELECT 'CL_WARD_WEEK', '基础护理落实到位（床单位、口腔、皮肤等）', 'SELF', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 20
	UNION ALL SELECT 'CL_WARD_WEEK', '分级护理巡视与措施符合级别要求', 'SELF', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 30
	UNION ALL SELECT 'CL_WARD_WEEK', '抢救车/急救物品完好、定位定量', 'SELF', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 40
	UNION ALL SELECT 'CL_WARD_WEEK', '高危患者标识与防护措施落实', 'SELF', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 50
	UNION ALL SELECT 'CL_HAND_HYGIENE', '洗手指征掌握正确', 'INSPECT', 1, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 10
	UNION ALL SELECT 'CL_HAND_HYGIENE', '七步洗手法步骤正确', 'INSPECT', 1, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 20
	UNION ALL SELECT 'CL_HAND_HYGIENE', '手消剂/皂液配备充足、在有效期内', 'INSPECT', 1, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 30
	UNION ALL SELECT 'CL_HAND_HYGIENE', '接触患者前后落实手卫生', 'INSPECT', 1, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 40
	-- MIXED：检查项（质控交证）+ 自查项（护理端交证）
	UNION ALL SELECT 'CL_WARD_MIXED', '治疗室/处置室物表清洁、分区标识清晰', 'INSPECT', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 10
	UNION ALL SELECT 'CL_WARD_MIXED', '医嘱执行核对规范、签名及时', 'INSPECT', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 20
	UNION ALL SELECT 'CL_WARD_MIXED', '跌倒/坠床高危标识与床旁防护到位', 'INSPECT', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 30
	UNION ALL SELECT 'CL_WARD_MIXED', '抢救车封条完好、物品在有效期内（病区自查）', 'SELF', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 40
	UNION ALL SELECT 'CL_WARD_MIXED', '护理文书当日完成、关键节点可追溯（病区自查）', 'SELF', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 50
	UNION ALL SELECT 'CL_WARD_MIXED', '分级护理巡视记录与级别一致（病区自查）', 'SELF', 2, 1,
		'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 60
) x ON x.code = c.code;
