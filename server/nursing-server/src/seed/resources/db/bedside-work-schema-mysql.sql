-- 床旁作业 + 流程步骤配置 + 作业事件台账。
-- category 是标准出站类别，action 是护理流程步骤码；厂家编码只由 adapter 映射。
SET NAMES utf8mb4;

DROP TABLE IF EXISTS lmn_bedside_work_log;
DROP TABLE IF EXISTS lmn_bedside_phase_def;
DROP TABLE IF EXISTS lmn_bedside_event;
DROP TABLE IF EXISTS lmn_bedside_work;
DROP TABLE IF EXISTS lmn_bedside_flow_step;

CREATE TABLE IF NOT EXISTS lmn_bedside_flow_step (
  id VARCHAR(32) NOT NULL,
  category VARCHAR(32) NOT NULL COMMENT 'MED_ORAL|MED_INJECT|INFUSION|SKIN|SPECIMEN|CARE_OP|CARE_OP_SCAN',
  flow_version INT NOT NULL DEFAULT 1 COMMENT '流程版本；建单时冻结',
  action VARCHAR(128) NOT NULL COMMENT '护理步骤码，即标准出站 action',
  action_name VARCHAR(64) NOT NULL,
  step_type VARCHAR(16) NOT NULL COMMENT 'EXEC 执行 / TOUR 巡视 / RECORD 文书',
  is_entry TINYINT NOT NULL DEFAULT 0 COMMENT '1=独立入口：不参与主链推进，由页面按钮单独触发',
  sort_no INT NOT NULL,
  required TINYINT NOT NULL DEFAULT 0 COMMENT '1=核心步骤标记（仅标识，不限制停用/删除）',
  enabled TINYINT NOT NULL DEFAULT 1 COMMENT '0=从链上移除（在途作业自动跳步）',
  scan_json TEXT NULL COMMENT '扫码步骤 JSON 数组',
  ui_options TEXT NULL COMMENT 'JSON：requireSecondCheck/intervalMinutes/enforceInterval/sheetCode/resultStep/extractJsonata/promptRates',
  his_writeback TINYINT NOT NULL DEFAULT 0 COMMENT '1=执行前必须取得 HIS 明确 ACK',
  name VARCHAR(64) NULL,
  remark VARCHAR(255) NULL,
  create_time DATETIME(3) NOT NULL,
  create_by VARCHAR(64) NULL,
  create_name VARCHAR(64) NULL,
  update_time DATETIME(3) NULL,
  update_by VARCHAR(64) NULL,
  update_name VARCHAR(64) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_bedside_flow_step (category, flow_version, action),
  KEY idx_bedside_flow_step_order (category, flow_version, sort_no),
  CONSTRAINT ck_bedside_flow_step_type CHECK (step_type IN ('EXEC','TOUR','RECORD')),
  CONSTRAINT ck_bedside_flow_step_entry CHECK (is_entry IN (0, 1)),
  CONSTRAINT ck_bedside_flow_step_required CHECK (required IN (0, 1)),
  CONSTRAINT ck_bedside_flow_step_enabled CHECK (enabled IN (0, 1)),
  CONSTRAINT ck_bedside_flow_step_writeback CHECK (his_writeback IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='床旁流程步骤配置（全院唯一流程）';

CREATE TABLE IF NOT EXISTS lmn_bedside_work (
  id VARCHAR(32) NOT NULL,
  category VARCHAR(32) NOT NULL COMMENT 'MED_ORAL|MED_INJECT|INFUSION|SKIN|SPECIMEN|CARE_OP|CARE_OP_SCAN',
  flow_version INT NOT NULL DEFAULT 1 COMMENT '建单时冻结的流程版本',
  status TINYINT NOT NULL COMMENT '-1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废',
  current_action VARCHAR(128) NULL COMMENT '当前待完成 action；空=已完成或未配置',
  group_id VARCHAR(64) NULL COMMENT '可选批次；成组输液=comboId',
  cure_no VARCHAR(64) NOT NULL,
  patient_id VARCHAR(64) NOT NULL,
  visit_id VARCHAR(64) NULL,
  ward_code VARCHAR(64) NULL,
  title VARCHAR(200) NOT NULL,
  barcode VARCHAR(128) NULL,
  source_type VARCHAR(32) NOT NULL,
  source_ref_id VARCHAR(128) NOT NULL,
  payload TEXT NULL,
  plan_time DATETIME(3) NULL,
  due_time DATETIME(3) NULL,
  started_at DATETIME(3) NULL,
  ended_at DATETIME(3) NULL,
  create_time DATETIME(3) NOT NULL,
  create_by VARCHAR(64) NULL,
  create_name VARCHAR(64) NULL,
  update_time DATETIME(3) NULL,
  update_by VARCHAR(64) NULL,
  update_name VARCHAR(64) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_bedside_work_source (source_type, source_ref_id),
  KEY idx_bedside_work_ward (ward_code, status, plan_time),
  KEY idx_bedside_work_cure (cure_no, status),
  KEY idx_bedside_work_group (group_id, status),
  KEY idx_bedside_work_barcode (cure_no, barcode, status),
  KEY idx_bedside_work_due (status, due_time),
  CONSTRAINT ck_bedside_work_status CHECK (status IN (-1, 1, 2, 3, 4))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='床旁作业';

CREATE TABLE IF NOT EXISTS lmn_bedside_event (
  id VARCHAR(32) NOT NULL,
  work_id VARCHAR(32) NOT NULL,
  category VARCHAR(32) NOT NULL,
  action VARCHAR(128) NOT NULL COMMENT '标准出站 action',
  action_name VARCHAR(64) NOT NULL,
  subject_key VARCHAR(192) NOT NULL COMMENT 'BE-WORK:{workId}:{action}',
  event_at DATETIME(3) NOT NULL,
  oper_emp_no VARCHAR(64) NULL,
  oper_name VARCHAR(64) NULL,
  other_emp_no VARCHAR(64) NULL COMMENT '复核人工号',
  other_name VARCHAR(64) NULL COMMENT '复核人姓名',
  payload_json TEXT NULL COMMENT '事件业务快照（滴速/文书抽数/皮试结果等）',
  outbound_status VARCHAR(16) NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS/LOCAL；HIS 未 ACK 不落事件',
  request_id VARCHAR(255) NOT NULL COMMENT '出站幂等号',
  his_ack LONGTEXT NULL,
  create_time DATETIME(3) NOT NULL,
  update_time DATETIME(3) NULL,
  update_by VARCHAR(64) NULL,
  update_name VARCHAR(64) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_bedside_event_subject (subject_key),
  KEY idx_bedside_event_work (work_id, event_at),
  CONSTRAINT fk_bedside_event_work FOREIGN KEY (work_id)
    REFERENCES lmn_bedside_work (id) ON DELETE CASCADE,
  CONSTRAINT ck_bedside_event_outbound CHECK (outbound_status IN ('SUCCESS','LOCAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='床旁执行事件与出站幂等';
