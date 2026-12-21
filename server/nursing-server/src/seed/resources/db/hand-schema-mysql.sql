-- 护理交班 · MySQL 8。开发阶段可先删后建。
-- --
-- 设计要点：
-- 1) lmn_hand_shift = 某病区某日某班次的一份交班单；lmn_hand_patient = 单内病人行。
-- 2) cure_no / ward_code / 工号为业务软关联；visit_id 仅可选快照，不对 lmn_patient / lmn_visit / lmn_sys_* 加 FK。
-- 3) 病人行保存交班时刻快照（床号、诊断等），历史查阅不随后来转床而变。
-- 4) 同一交班单内同一诊疗号唯一：uk_lmn_hand_patient_shift_cure。
-- 5) 同病区同日同班有效单：lmn_hand_shift.active_key 唯一（作废置空可再建）。
-- 6) 明细 → 主表：同模块内 FK + ON DELETE CASCADE。
-- 7) 审计：新建必填 create_*；修改必填 update_*（库列可空）。
-- 8) lmn_hand_patient_model / lmn_hand_patient_model_rule：填写模型与 JSONata 匹配规则；model_code 软关联。

DROP TABLE IF EXISTS lmn_hand_patient_model_rule;
DROP TABLE IF EXISTS lmn_hand_patient_model;
DROP TABLE IF EXISTS lmn_hand_patient;
DROP TABLE IF EXISTS lmn_hand_shift;
DROP TABLE IF EXISTS lmn_hand_shift_tpl;

CREATE TABLE lmn_hand_shift_tpl (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	scope VARCHAR(16) NOT NULL COMMENT 'GLOBAL 全院默认 / WARD 病区覆盖',
	ward_code VARCHAR(64) NOT NULL DEFAULT '' COMMENT '病区编码；GLOBAL 存空串',
	code VARCHAR(32) NOT NULL COMMENT '班次编码，写入 lmn_hand_shift.shift_type',
	name VARCHAR(64) NOT NULL COMMENT '显示名',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	start_time VARCHAR(8) NOT NULL COMMENT '开始时刻 HH:mm，可跨日',
	end_time VARCHAR(8) NOT NULL COMMENT '结束时刻 HH:mm（半开区间）',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_hand_shift_tpl PRIMARY KEY (id),
	CONSTRAINT uk_lmn_hand_shift_tpl UNIQUE (scope, ward_code, code),
	CONSTRAINT ck_lmn_hand_shift_tpl_scope CHECK (scope IN ('GLOBAL', 'WARD')),
	CONSTRAINT ck_lmn_hand_shift_tpl_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='交班班次模板：全院默认 GLOBAL + 病区覆盖 WARD';

CREATE INDEX idx_lmn_hand_shift_tpl_ward ON lmn_hand_shift_tpl (scope, ward_code, enabled, sort_order);

INSERT INTO lmn_hand_shift_tpl (scope, ward_code, code, name, sort_order, start_time, end_time, enabled, create_time, create_by, create_name)
VALUES ('GLOBAL', '', 'DAY', '白班', 10, '08:00', '16:00', 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');
INSERT INTO lmn_hand_shift_tpl (scope, ward_code, code, name, sort_order, start_time, end_time, enabled, create_time, create_by, create_name)
VALUES ('GLOBAL', '', 'EVENING', '小夜', 20, '16:00', '22:00', 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');
INSERT INTO lmn_hand_shift_tpl (scope, ward_code, code, name, sort_order, start_time, end_time, enabled, create_time, create_by, create_name)
VALUES ('GLOBAL', '', 'NIGHT', '大夜', 30, '22:00', '08:00', 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');


CREATE TABLE lmn_hand_shift (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	ward_code VARCHAR(64) NOT NULL COMMENT '病区编码，对齐 lmn_sys_dept.his_code 或 code，软关联',
	ward_name VARCHAR(100) NULL COMMENT '病区名称快照',
	shift_date DATE NOT NULL COMMENT '交班所属业务日期',
	shift_type VARCHAR(16) NOT NULL COMMENT '班次：DAY 白班 / EVENING 小夜 / NIGHT 大夜（可扩展）',
	status VARCHAR(16) NOT NULL COMMENT 'DRAFT 拟稿 / SUBMITTED 已交班 / ACCEPTED 已接班 / CANCELLED 作废',
	from_emp_no VARCHAR(64) NULL COMMENT '交班人工号，对齐 lmn_sys_user.emp_no',
	from_name VARCHAR(100) NULL COMMENT '交班人姓名快照',
	to_emp_no VARCHAR(64) NULL COMMENT '接班人工号',
	to_name VARCHAR(100) NULL COMMENT '接班人姓名快照',
	submit_time DATETIME NULL COMMENT '交班确认时间',
	accept_time DATETIME NULL COMMENT '接班确认时间',
	summary VARCHAR(2000) NULL COMMENT '本班病区综述（可自动生成后人工改）',
	in_count INT NOT NULL DEFAULT 0 COMMENT '在院人数快照',
	out_count INT NOT NULL DEFAULT 0 COMMENT '本班出院人数快照',
	transfer_in INT NOT NULL DEFAULT 0 COMMENT '本班转入',
	transfer_out INT NOT NULL DEFAULT 0 COMMENT '本班转出',
	admit_count INT NOT NULL DEFAULT 0 COMMENT '本班新入',
	critical_count INT NOT NULL DEFAULT 0 COMMENT '病危/病重等重点人数快照',
	ext_properties LONGTEXT NULL COMMENT '扩展 JSON',
	active_key VARCHAR(160) NULL COMMENT '有效单唯一键 ward|date|type；CANCELLED 置空',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_hand_shift PRIMARY KEY (id),
	CONSTRAINT uk_lmn_hand_shift_active UNIQUE (active_key),
	CONSTRAINT ck_lmn_hand_shift_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='护理交班单（病区+日期+班次）';

CREATE INDEX idx_lmn_hand_shift_ward_date ON lmn_hand_shift (ward_code, shift_date, shift_type);
CREATE INDEX idx_lmn_hand_shift_status ON lmn_hand_shift (status, shift_date);

CREATE TABLE lmn_hand_patient (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	shift_id BIGINT NOT NULL COMMENT '所属交班单',
	visit_id BIGINT NULL COMMENT '可选：对齐 lmn_visit.id 快照，业务关联以 cure_no 为准',
	patient_id VARCHAR(64) NULL COMMENT '对齐 lmn_patient.patient_id，软关联',
	his_visit_id VARCHAR(64) NULL COMMENT 'HIS 就诊流水快照',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号；业务主关联，对齐 lmn_visit.cure_no',
	bed_no VARCHAR(32) NULL COMMENT '床号快照',
	patient_name VARCHAR(100) NULL COMMENT '姓名快照',
	sex VARCHAR(8) NULL COMMENT '性别快照',
	age_text VARCHAR(32) NULL COMMENT '年龄快照',
	nurse_level VARCHAR(32) NULL COMMENT '护理等级 code 快照',
	danger_level VARCHAR(32) NULL COMMENT '病危病重等快照',
	diagnosis VARCHAR(500) NULL COMMENT '诊断快照',
	category VARCHAR(32) NOT NULL DEFAULT 'IN_WARD' COMMENT 'IN_WARD/ADMIT/DISCHARGE/TRANSFER_IN/TRANSFER_OUT/FOCUS',
	model_code VARCHAR(32) NULL COMMENT '病人填写模型快照',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序，通常按床号',
	included TINYINT NOT NULL DEFAULT 1 COMMENT '1 列入本班宣读 / 0 仅存档不念',
	focus_note VARCHAR(2000) NULL COMMENT '交班要点（普通病人够用）',
	situation VARCHAR(1000) NULL COMMENT 'SBAR-S 现状',
	background VARCHAR(1000) NULL COMMENT 'SBAR-B 背景',
	assessment VARCHAR(1000) NULL COMMENT 'SBAR-A 评估',
	recommendation VARCHAR(1000) NULL COMMENT 'SBAR-R 建议',
	todo_text VARCHAR(1000) NULL COMMENT '下班待办摘要',
	risk_tags VARCHAR(200) NULL COMMENT '风险小标快照，如 危,重,坠',
	ext_properties LONGTEXT NULL COMMENT '扩展 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_hand_patient PRIMARY KEY (id),
	CONSTRAINT ck_lmn_hand_patient_included CHECK (included IN (0, 1)),
	CONSTRAINT fk_lmn_hand_patient_shift FOREIGN KEY (shift_id)
		REFERENCES lmn_hand_shift (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='交班单病人行（交班时刻快照+要点）';

CREATE INDEX idx_lmn_hand_patient_shift ON lmn_hand_patient (shift_id, sort_order, id);
CREATE INDEX idx_lmn_hand_patient_cure ON lmn_hand_patient (cure_no);
CREATE UNIQUE INDEX uk_lmn_hand_patient_shift_cure ON lmn_hand_patient (shift_id, cure_no);

CREATE TABLE lmn_hand_patient_model (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	code VARCHAR(32) NOT NULL COMMENT '模型编码：NORMAL / SBAR / DISCHARGE…',
	name VARCHAR(64) NOT NULL COMMENT '显示名',
	fields_json LONGTEXT NOT NULL COMMENT '字段清单 JSON，如 [{"code":"focus_note","required":true}]',
	default_json LONGTEXT NULL COMMENT '逐字段默认文案 JSON；每个值可为固定文字或 JSONata 表达式',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_hand_patient_model PRIMARY KEY (id),
	CONSTRAINT uk_lmn_hand_patient_model_code UNIQUE (code),
	CONSTRAINT ck_lmn_hand_patient_model_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='交班病人填写模型';

INSERT INTO lmn_hand_patient_model (code, name, fields_json, default_json, sort_order, enabled, create_time, create_by, create_name)
VALUES (
	'NORMAL', '普通交班',
	'[{"code":"focus_note","required":true},{"code":"todo_text","required":false}]',
	'{"focus_note":"bedNo & \\"床 \\" & name & \\"，\\" & (diagnosis ? diagnosis : \\"无特殊\\") & \\"；病情稳定，按级护理。\\"","todo_text":"本班按级护理，观察病情变化。"}',
	10, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'
);
INSERT INTO lmn_hand_patient_model (code, name, fields_json, default_json, sort_order, enabled, create_time, create_by, create_name)
VALUES (
	'SBAR', 'SBAR 重点交班',
	'[{"code":"situation","required":true},{"code":"background","required":true},{"code":"assessment","required":true},{"code":"recommendation","required":true},{"code":"todo_text","required":false}]',
	'{"situation":"bedNo & \\"床 \\" & name & \\"，\\" & (diagnosis ? diagnosis : \\"无特殊\\") & (riskTags ? \\"；风险：\\" & riskTags : \\"\\") & \\"。\\"","background":"diagnosis ? diagnosis : \\"既往史待补充\\"","assessment":"\\"护理级别：\\" & (nurseLevel ? nurseLevel : \\"未评估\\") & \\"，接班复测生命体征。\\"","recommendation":"床旁交接管路、皮肤及风险防范措施。","todo_text":"本班重点观察病情变化并记录。"}',
	20, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'
);
INSERT INTO lmn_hand_patient_model (code, name, fields_json, default_json, sort_order, enabled, create_time, create_by, create_name)
VALUES (
	'DISCHARGE', '出院交班',
	'[{"code":"focus_note","required":true}]',
	'{"focus_note":"bedNo & \\"床 \\" & name & \\"，本班出院，已完成出院宣教。\\""}',
	30, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'
);

CREATE TABLE lmn_hand_patient_model_rule (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	model_code VARCHAR(32) NOT NULL COMMENT '命中后采用的模型编码，软关联 lmn_hand_patient_model.code',
	priority INT NOT NULL DEFAULT 100 COMMENT '优先级；数值越大优先（higher wins）',
	match_json LONGTEXT NOT NULL COMMENT 'JSONata 布尔表达式；输入开班就诊快照(lmn_visit+patient)+category/hasDanger；空或 true=兜底',
	ward_code VARCHAR(64) NOT NULL DEFAULT '' COMMENT '病区编码；空串=全院；非空=仅该病区覆盖',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_hand_patient_model_rule PRIMARY KEY (id),
	CONSTRAINT ck_lmn_hand_patient_model_rule_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='交班病人模型匹配规则（全院/病区）';

CREATE INDEX idx_lmn_hand_patient_model_rule_ward ON lmn_hand_patient_model_rule (ward_code, enabled, priority);

-- 现阶段规则只用「护理级别 + 风险标」判断（病危/病重值域不统一，暂不作为匹配依据）
-- 特级护理或风险标含 危/重 → SBAR；其余 → NORMAL（priority 越大越优先；true 为兜底）
INSERT INTO lmn_hand_patient_model_rule (model_code, priority, match_json, ward_code, enabled, create_time, create_by, create_name)
VALUES ('NORMAL', 10, 'true', '', 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');
INSERT INTO lmn_hand_patient_model_rule (model_code, priority, match_json, ward_code, enabled, create_time, create_by, create_name)
VALUES ('SBAR', 100, 'nurseLevel = "SPECIAL" or $contains(riskTags, "危") or $contains(riskTags, "重")', '', 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');
