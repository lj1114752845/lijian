-- 手术安排台账（独立业务实体，不再把手术信息镜像到就诊/任务标题上）。
-- 一台手术一行：同一就诊多次手术 → 多行；HIS 重推按 (cure_no, his_surgery_id) 幂等更新。
-- 取消/完成只改 status，不删行；任务侧关联走规则派生 payload（surgeryId/surgeryName），无外键列。
-- 本文件是「全量重建」语义（首句 DROP），由 createSheetTables 装载；
-- 存量库请用 gradlew initSurgerySchema（表已存在时跳过建表，不清数据）。
-- 依赖：usp_temp_sheet_week 会查本表取手术日，建表须早于过程安装。
SET NAMES utf8mb4;

DROP TABLE IF EXISTS lmn_surgery;

CREATE TABLE lmn_surgery (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
  his_surgery_id VARCHAR(64) NOT NULL COMMENT 'HIS 手术安排号',
  cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
  patient_id VARCHAR(64) NOT NULL COMMENT '病人主索引',
  visit_id BIGINT NULL COMMENT 'lmn_visit.id；床号等就诊信息按此关联，不在本表冗余',
  ward_code VARCHAR(64) NULL COMMENT '病区编码快照（按病区统计手术用）',
  surgery_name VARCHAR(200) NOT NULL COMMENT '手术名称',
  surgery_code VARCHAR(64) NULL COMMENT 'HIS 手术编码（报文暂未推，预留）',
  surgery_level VARCHAR(32) NULL COMMENT '手术等级（报文暂未推，预留）',
  scheduled_time DATETIME NULL COMMENT '排期时间（HIS scheduledTime）',
  actual_start_time DATETIME NULL COMMENT '实际开始时间（HIS 报手术中时写入，只补不清；「手术中」看这个）',
  actual_end_time DATETIME NULL COMMENT '实际结束时间（HIS 报完成时写入，只补不清）',
  or_name VARCHAR(100) NULL COMMENT '手术室',
  surgeon_name VARCHAR(100) NULL COMMENT '主刀医生',
  anesthesia_type VARCHAR(64) NULL COMMENT '麻醉方式（报文暂未推，预留）',
  incision_grade VARCHAR(32) NULL COMMENT '切口等级（报文暂未推，预留）',
  pre_op_prep VARCHAR(500) NULL COMMENT '术前准备要求（HIS preOpPrep）',
  status TINYINT NOT NULL DEFAULT -1 COMMENT '结论码(WorkStatus)：-1 未结束（已排期/手术中）/ 1 已完成 / 2 已取消；手术中看 actual_start_time',
  status_reason VARCHAR(255) NULL COMMENT '取消或终止原因',
  source_event VARCHAR(64) NOT NULL DEFAULT 'INTEGRATION' COMMENT '来源事件码',
  last_payload LONGTEXT NULL COMMENT '最近一次原始报文 JSON；入站流水 30 天清理后仍可追溯',
  first_received_at DATETIME NOT NULL COMMENT '首次接收时间',
  last_received_at DATETIME NOT NULL COMMENT '最后接收时间',
  create_time DATETIME NOT NULL COMMENT '创建时间',
  create_by VARCHAR(64) NULL COMMENT '创建人工号',
  create_name VARCHAR(100) NULL COMMENT '创建人姓名',
  update_time DATETIME NULL COMMENT '最后更新时间',
  update_by VARCHAR(64) NULL COMMENT '更新人工号',
  update_name VARCHAR(100) NULL COMMENT '更新人姓名',
  CONSTRAINT pk_lmn_surgery PRIMARY KEY (id),
  CONSTRAINT ck_lmn_surgery_status CHECK (status IN (-1, 1, 2))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='手术安排台账；一台手术一行';

-- 同一就诊内 HIS 手术号唯一；不同就诊互不影响
CREATE UNIQUE INDEX uk_lmn_surgery_his ON lmn_surgery (cure_no, his_surgery_id);
CREATE INDEX idx_lmn_surgery_visit ON lmn_surgery (visit_id, scheduled_time);
CREATE INDEX idx_lmn_surgery_status ON lmn_surgery (status, scheduled_time);
