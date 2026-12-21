-- 危急值独立表：HIS 入站唯一数据源；弹窗签收 / 检查检验记录 / 作废均读本表，
-- 不再写入 lmn_nurse_task（该表已无危急值任务类型）。

DROP TABLE IF EXISTS lmn_critical_value;

CREATE TABLE lmn_critical_value (
	id CHAR(32) NOT NULL COMMENT '主键',
	critical_id VARCHAR(128) NOT NULL COMMENT 'HIS 危急值唯一号（幂等键）',
	kind VARCHAR(16) NOT NULL DEFAULT 'LAB' COMMENT 'LAB 检验 / EXAM 检查',
	status TINYINT NOT NULL DEFAULT -1 COMMENT 'WorkStatus：-1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废',
	patient_id VARCHAR(64) NOT NULL DEFAULT '',
	visit_id VARCHAR(64) NULL,
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
	ward_code VARCHAR(64) NULL COMMENT '报告时病区快照',
	item_code VARCHAR(64) NULL,
	item_name VARCHAR(200) NULL,
	result_value VARCHAR(200) NULL,
	result_unit VARCHAR(64) NULL,
	critical_level VARCHAR(64) NULL,
	apply_no VARCHAR(64) NULL COMMENT '关联申请单号',
	notify_remark VARCHAR(500) NULL,
	report_time DATETIME NOT NULL COMMENT '报告时间（HIS reportTime）',
	due_time DATETIME NULL COMMENT '签收截止',
	sign_off_time DATETIME NULL,
	sign_off_by VARCHAR(64) NULL,
	sign_off_name VARCHAR(100) NULL,
	source_event VARCHAR(64) NULL,
	payload LONGTEXT NULL COMMENT 'HIS 标准消息业务字段 JSON',
	create_time DATETIME NOT NULL,
	create_by VARCHAR(64) NOT NULL,
	create_name VARCHAR(100) NOT NULL,
	update_time DATETIME NULL,
	update_by VARCHAR(64) NULL,
	update_name VARCHAR(100) NULL,
	CONSTRAINT pk_lmn_critical_value PRIMARY KEY (id),
	CONSTRAINT ck_lmn_critical_value_status CHECK (status IN (-1, 1, 2, 4))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='危急值（HIS 入站 / 签收 / 作废）';

CREATE UNIQUE INDEX uk_lmn_critical_value_critical_id ON lmn_critical_value (critical_id);
CREATE INDEX idx_lmn_critical_value_cure ON lmn_critical_value (cure_no, status, report_time);
CREATE INDEX idx_lmn_critical_value_open ON lmn_critical_value (status, due_time);
