-- 医疗文书（模板/项/选项/填写/明细/常用）· MySQL 8。开发阶段先删后建，可整文件重跑。
-- 库字符集 utf8mb4。文书无版本：一码一行。
-- 审计：新建必填 create_*；修改必填 update_*（库列可空）。

DROP TABLE IF EXISTS lmn_sheet_record_detail;
DROP TABLE IF EXISTS lmn_sheet_record;
DROP TABLE IF EXISTS lmn_sheet_usage;
DROP TABLE IF EXISTS lmn_sheet_item_option;
DROP TABLE IF EXISTS lmn_sheet_item;
DROP TABLE IF EXISTS lmn_sheet_summary;
DROP TABLE IF EXISTS lmn_sheet;

CREATE TABLE lmn_sheet (
	code VARCHAR(64) NOT NULL COMMENT '文书编码（主键）',
	name VARCHAR(200) NOT NULL COMMENT '显示名',
	category VARCHAR(64) NULL COMMENT '分类',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '0 停用 / 1 启用；不是填写状态',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '列表排序',
	tags VARCHAR(500) NULL COMMENT '标签，逗号分隔',
	record_visible TINYINT NOT NULL DEFAULT 0 COMMENT '1=护理记录页可见并可查询；0=记录页不出现',
	assess_hidden TINYINT NOT NULL DEFAULT 0 COMMENT '1=评估目录与评估历史不可见；0=可见',
	ext_properties LONGTEXT NULL COMMENT '模板扩展 JSON：PrintMargin、IsLandscape、NeedAudit、AppSource、HideUnderlineInPreview、PrintEditable',
	ce_document LONGTEXT NULL COMMENT 'CE 版式文档 JSON（canvas-editor getValue().data）；单表填写/预览/设计器',
	record_ce_document LONGTEXT NULL COMMENT '记录模块 CE 预览版式（横版表格；与 ce_document 独立）',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_sheet PRIMARY KEY (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文书模板，一码一行';

CREATE INDEX idx_lmn_sheet_enabled_sort ON lmn_sheet (enabled, sort_order, code);
CREATE INDEX idx_lmn_sheet_cat ON lmn_sheet (category);
CREATE INDEX idx_lmn_sheet_name ON lmn_sheet (name);

CREATE TABLE lmn_sheet_item (
	sheet_code VARCHAR(64) NOT NULL COMMENT '所属文书编码',
	code VARCHAR(64) NOT NULL COMMENT '字段编码，同文书内唯一；明细 field_code 对应该码',
	caption VARCHAR(200) NOT NULL COMMENT '标题',
	control_type VARCHAR(32) NOT NULL COMMENT '控件类型：Text/Number/Memo/Date/DateTime/Time/Bool/Select/Combobox/MultiSelect/Radio/Checkbox/DataSource/Hidden/TableSheet/Image/Video/File',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '字段排序',
	group_name VARCHAR(100) NULL COMMENT '分组显示名，不拆分组表',
	mapping_code VARCHAR(64) NULL COMMENT '可选业务映射码（列保留；抽数走 EXTRACT / Item.<项码>）',
	option_source_script LONGTEXT NULL COMMENT '动态选项脚本；有值则不插 lmn_sheet_item_option',
	preload_script LONGTEXT NULL COMMENT '新建预填脚本；打开已有记录不执行，后台只存原文',
	trigger_fields VARCHAR(500) NULL COMMENT '依赖字段码，逗号分隔，可含 $PARAM',
	ui_expr LONGTEXT NULL COMMENT '显隐/必填等 UI 脚本',
	data_expr LONGTEXT NULL COMMENT '赋值/计算脚本',
	on_click_script LONGTEXT NULL COMMENT '按钮点击脚本',
	ext_properties LONGTEXT NULL COMMENT '字段扩展 JSON：Hide、Required、ReadOnly、Unit、ColSpan 等，不拆列',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sheet_item PRIMARY KEY (sheet_code, code),
	CONSTRAINT fk_lmn_sheet_item_sheet FOREIGN KEY (sheet_code)
		REFERENCES lmn_sheet (code) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文书字段定义';

CREATE INDEX idx_lmn_sheet_item_sort ON lmn_sheet_item (sheet_code, sort_order);
CREATE INDEX idx_lmn_sheet_item_mapping ON lmn_sheet_item (mapping_code);

CREATE TABLE lmn_sheet_item_option (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	sheet_code VARCHAR(64) NOT NULL COMMENT '所属文书编码',
	item_code VARCHAR(64) NOT NULL COMMENT '所属字段编码',
	value VARCHAR(128) NOT NULL COMMENT '选项编码',
	text VARCHAR(200) NOT NULL COMMENT '选项显示名',
	parent VARCHAR(128) NULL COMMENT '树父节点的 value，不是 id',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '选项排序',
	is_default TINYINT NOT NULL DEFAULT 0 COMMENT '1 默认选中 / 0 否',
	weighted_score DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '加权分',
	allow_additional TINYINT NOT NULL DEFAULT 0 COMMENT '1 允许「其他」手输备注 / 0 否',
	ext_properties LONGTEXT NULL COMMENT '选项扩展 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sheet_item_option PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sheet_item_option UNIQUE (sheet_code, item_code, value),
	CONSTRAINT fk_lmn_sheet_item_option_item FOREIGN KEY (sheet_code, item_code)
		REFERENCES lmn_sheet_item (sheet_code, code) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='静态选项；有 option_source_script 的字段不插；动态选项不入库';

CREATE TABLE lmn_sheet_record (
	id CHAR(32) NOT NULL COMMENT '服务端生成的时间有序 UUID（32位hex，无横线）',
	sheet_code VARCHAR(64) NOT NULL COMMENT '文书编码',
	patient_id VARCHAR(64) NOT NULL COMMENT 'HIS 患者主索引，必填；首次暂存后不准改',
	visit_id VARCHAR(64) NULL COMMENT '可选内部就诊 ID 快照；业务关联以 cure_no 为准',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号，必填；跨业务主关联对齐 lmn_visit.cure_no',
	record_time DATETIME NULL COMMENT '文书业务记录时间',
	submit_time DATETIME NULL COMMENT '归档时间',
	score DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '本次文书总分',
	status TINYINT NOT NULL COMMENT '1 草稿 / 2 归档；库中不存未保存状态 0',
	signer_id VARCHAR(64) NULL COMMENT '签名人工号（临床签署，与操作人不是同一套）',
	signer_name VARCHAR(100) NULL COMMENT '签名人姓名',
	sign_time DATETIME NULL COMMENT '签名时间',
	ca_sign_json LONGTEXT NULL COMMENT 'CA 签名结果 JSON（未签为空；与 signer_* 业务签名分开；接厂商后再写）',
	details_json LONGTEXT NULL COMMENT '填写明细整单快照 JSON（fieldCode→cell）；打开/预览优先读此列，与 lmn_sheet_record_detail 同事务双写',
	create_time DATETIME NOT NULL COMMENT '入库时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建操作人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建操作人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新操作人工号',
	update_name VARCHAR(100) NULL COMMENT '更新操作人姓名',
	CONSTRAINT pk_lmn_sheet_record PRIMARY KEY (id),
	CONSTRAINT ck_lmn_sheet_record_status CHECK (status IN (1, 2)),
	CONSTRAINT fk_lmn_sheet_record_sheet FOREIGN KEY (sheet_code)
		REFERENCES lmn_sheet (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='一次填写；病人挂在本表';

CREATE INDEX idx_lmn_sheet_record_cure ON lmn_sheet_record (cure_no, sheet_code, status);
CREATE INDEX idx_lmn_sheet_record_patient ON lmn_sheet_record (patient_id, visit_id, sheet_code, status);
CREATE INDEX idx_lmn_sheet_record_sheet ON lmn_sheet_record (sheet_code);

CREATE TABLE lmn_sheet_record_detail (
	record_id CHAR(32) NOT NULL COMMENT '所属填写记录 ID',
	field_code VARCHAR(64) NOT NULL COMMENT '字段编码，对应 lmn_sheet_item.code',
	mapping_code VARCHAR(64) NULL COMMENT '保存时快照的可选业务映射码（列保留）',
	value LONGTEXT NULL COMMENT '存储值；多选逗号分隔',
	text LONGTEXT NULL COMMENT '显示文本（选项名或自由文本；不含「其他」手输）',
	additional_text LONGTEXT NULL COMMENT '「其他」类补充说明',
	score DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '分项分值',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sheet_record_detail PRIMARY KEY (record_id, field_code),
	CONSTRAINT fk_lmn_sheet_record_detail_record FOREIGN KEY (record_id)
		REFERENCES lmn_sheet_record (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='填写明细，不含病人列；不要外键到 lmn_sheet_item';

CREATE INDEX idx_lmn_sheet_record_detail_field ON lmn_sheet_record_detail (field_code);
CREATE INDEX idx_lmn_sheet_record_detail_mapping ON lmn_sheet_record_detail (mapping_code);

-- 护士个人文书使用次数（评估页目录「常用」；不进 SHEET_CATEGORY）
CREATE TABLE lmn_sheet_usage (
	user_code VARCHAR(64) NOT NULL COMMENT '护士工号',
	sheet_code VARCHAR(64) NOT NULL COMMENT '文书码',
	use_count INT NOT NULL DEFAULT 0 COMMENT '使用次数',
	last_used_at DATETIME NOT NULL COMMENT '最近使用时间',
	CONSTRAINT pk_lmn_sheet_usage PRIMARY KEY (user_code, sheet_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='护士个人文书使用次数（目录常用）';

CREATE INDEX idx_lmn_sheet_usage_user_rank
	ON lmn_sheet_usage (user_code, use_count DESC, last_used_at DESC);
