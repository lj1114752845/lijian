-- 体温单通用录入 · MySQL 8（开发期全量）
DROP TABLE IF EXISTS lmn_vital_record;
DROP TABLE IF EXISTS lmn_vital_item;
DROP TABLE IF EXISTS lmn_vital_day_item;
DROP TABLE IF EXISTS lmn_vital_sign_item;

-- 时点体征配置：CHART=图内固定项（可停用/配上下限）；EXTRA=扩充项（只录表不进图）
CREATE TABLE lmn_vital_sign_item (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	code VARCHAR(64) NOT NULL COMMENT '写入 lmn_vital_item.item_code',
	name VARCHAR(100) NOT NULL COMMENT '侧栏标签',
	kind VARCHAR(16) NOT NULL COMMENT 'CHART|EXTRA',
	unit VARCHAR(32) NULL COMMENT '展示单位',
	value_min DECIMAL(12, 4) NULL COMMENT '最小值；空=不校下界',
	value_max DECIMAL(12, 4) NULL COMMENT '最大值；空=不校上界',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序，小在前',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_vital_sign_item PRIMARY KEY (id),
	CONSTRAINT uk_lmn_vital_sign_item_code UNIQUE (code),
	CONSTRAINT ck_lmn_vital_sign_item_kind CHECK (kind IN ('CHART', 'EXTRA')),
	CONSTRAINT ck_lmn_vital_sign_item_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='体温单时点体征配置';

CREATE INDEX idx_lmn_vital_sign_item_sort ON lmn_vital_sign_item (enabled, sort_order, id);

INSERT INTO lmn_vital_sign_item (code, name, kind, unit, value_min, value_max, sort_order, enabled, create_time, create_by, create_name) VALUES
('temp', '体温', 'CHART', '℃', 25, 47, 10, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('pulse', '脉搏', 'CHART', '次/分', 10, 300, 20, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('hr', '心率', 'CHART', '次/分', 10, 300, 30, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('resp', '呼吸', 'CHART', '次/分', 0, 120, 40, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('bp', '血压', 'CHART', 'mmHg', 0, 300, 50, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('pain', '疼痛', 'CHART', '分', 0, 10, 60, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');

-- 日项目配置（唯一真相）：code 落库；chart_key 底栏槽；mapping 可选保留（IO 主路径 EXTRACT.IO_LINE）
CREATE TABLE lmn_vital_day_item (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	code VARCHAR(64) NOT NULL COMMENT '写入 lmn_vital_item.item_code，可配置',
	name VARCHAR(100) NOT NULL COMMENT '侧栏标签',
	widget VARCHAR(32) NOT NULL COMMENT 'NUMBER|TEXT|SUGGEST',
	source VARCHAR(32) NOT NULL COMMENT 'HAND|IO_SHEET|ALLERGY',
	chart_key VARCHAR(64) NULL COMMENT '体温单底栏槽：intake|output|urine|stool|drainage|height|weight|allergy；空=不进标准底栏',
	mapping VARCHAR(64) NULL COMMENT '可选保留键；IO_SHEET 拉数主路径为 EXTRACT.IO_LINE',
	unit VARCHAR(32) NULL COMMENT 'NUMBER 展示单位',
	value_min DECIMAL(12, 4) NULL COMMENT 'NUMBER 最小值；空=不校下界',
	value_max DECIMAL(12, 4) NULL COMMENT 'NUMBER 最大值；空=不校上界',
	span VARCHAR(16) NOT NULL DEFAULT 'HALF' COMMENT 'HALF 半行 / FULL 整行',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序，小在前',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	suggest_options VARCHAR(2000) NULL COMMENT 'SUGGEST 选项 JSON 字符串数组',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_vital_day_item PRIMARY KEY (id),
	CONSTRAINT uk_lmn_vital_day_item_code UNIQUE (code),
	CONSTRAINT ck_lmn_vital_day_item_widget CHECK (widget IN ('NUMBER', 'TEXT', 'SUGGEST')),
	CONSTRAINT ck_lmn_vital_day_item_source CHECK (source IN ('HAND', 'IO_SHEET', 'ALLERGY')),
	CONSTRAINT ck_lmn_vital_day_item_span CHECK (span IN ('HALF', 'FULL')),
	CONSTRAINT ck_lmn_vital_day_item_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='体温单日项目配置';

CREATE INDEX idx_lmn_vital_day_item_sort ON lmn_vital_day_item (enabled, sort_order, id);

INSERT INTO lmn_vital_day_item (code, name, widget, source, chart_key, mapping, unit, value_min, value_max, span, sort_order, enabled, suggest_options, create_time, create_by, create_name) VALUES
('intake', '总入量', 'NUMBER', 'IO_SHEET', 'intake', 'io_total_in', 'ml', 0, 20000, 'HALF', 10, 1, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('output', '总出量', 'NUMBER', 'IO_SHEET', 'output', 'io_total_out', 'ml', 0, 20000, 'HALF', 20, 1, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('urine', '尿量', 'NUMBER', 'IO_SHEET', 'urine', 'io_urine', 'ml', 0, 20000, 'HALF', 30, 1, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('stool', '大便', 'SUGGEST', 'IO_SHEET', 'stool', 'io_stool', NULL, NULL, NULL, 'FULL', 40, 1, '["※","*","E/0","E/1","E/2","0","1","2","3"]', CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('drainage', '引流量', 'NUMBER', 'IO_SHEET', 'drainage', 'io_drainage', 'ml', 0, 20000, 'HALF', 50, 1, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('height', '身高', 'NUMBER', 'HAND', 'height', NULL, 'cm', 0, 250, 'HALF', 60, 1, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('weight', '体重', 'NUMBER', 'HAND', 'weight', NULL, 'kg', 0, 500, 'HALF', 70, 1, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'),
('allergy', '过敏药', 'TEXT', 'ALLERGY', 'allergy', NULL, NULL, NULL, NULL, 'FULL', 80, 1, NULL, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化');

-- 体温单项明细：只存明细值；就诊归属与时点/日期全部由 lmn_vital_record 持有
-- 通过 group_id 与总表一一对应（逻辑记录 = 总表 1 条 + 项表 N 条）
CREATE TABLE lmn_vital_item (
	id CHAR(32) NOT NULL COMMENT '主键',
	group_id CHAR(32) NOT NULL COMMENT '关联 lmn_vital_record.group_id',
	item_code VARCHAR(64) NOT NULL COMMENT '指标码：temp/pulse/hr/resp/bp/pain/urine 等（程序约定）',
	value VARCHAR(64) NULL COMMENT '主值',
	value1 VARCHAR(64) NULL COMMENT '体征值 1',
	value2 VARCHAR(64) NULL COMMENT '体征值 2',
	value3 VARCHAR(64) NULL COMMENT '体征值 3',
	value4 VARCHAR(64) NULL COMMENT '体征值 4',
	remark VARCHAR(500) NULL COMMENT '备注',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_vital_item PRIMARY KEY (id),
	CONSTRAINT uk_lmn_vital_item_group_code UNIQUE (group_id, item_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='体温单项明细（归属/时点见 lmn_vital_record）';

-- 体温单保存记录（总表）：一个逻辑记录（时点/日）只有一条；每次保存覆盖项表并更新 items_json 当前版快照
-- ca_sign_json 为第三方 CA 签名结果预留位（未接入时为空）
CREATE TABLE lmn_vital_record (
	id CHAR(32) NOT NULL COMMENT '主键',
	group_id CHAR(32) NOT NULL COMMENT '与 lmn_vital_item.group_id 一致',
	visit_id BIGINT NOT NULL COMMENT '就诊 ID',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
	patient_id VARCHAR(64) NOT NULL COMMENT '患者主索引',
	ward_code VARCHAR(64) NULL COMMENT '病区编码',
	record_kind VARCHAR(16) NOT NULL COMMENT 'SLOT 时点体征 / DAY 日项目',
	record_time DATETIME NOT NULL COMMENT '时点（DAY 取当日 00:00）',
	record_date DATE NULL COMMENT '日项目日期；SLOT 为空',
	entry_mode VARCHAR(16) NULL COMMENT '录入模式：ROUTINE|FREE|H24；DAY 为空',
	items_json LONGTEXT NOT NULL COMMENT '当前版项快照（JSON）',
	ca_sign_json LONGTEXT NULL COMMENT '第三方 CA 签名结果（未接入为空）',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_vital_record PRIMARY KEY (id),
	CONSTRAINT uk_lmn_vital_record_group UNIQUE (group_id),
	CONSTRAINT uk_lmn_vital_record_key UNIQUE (cure_no, record_kind, record_time),
	CONSTRAINT ck_lmn_vital_record_kind CHECK (record_kind IN ('SLOT', 'DAY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='体温单保存记录（总表）';

CREATE INDEX idx_vital_record_cure_time ON lmn_vital_record (cure_no, record_time);
CREATE INDEX idx_vital_record_visit_time ON lmn_vital_record (visit_id, record_time);
