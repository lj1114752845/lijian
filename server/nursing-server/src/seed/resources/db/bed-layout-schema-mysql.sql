-- 通用 UI 布局 · MySQL 8（床卡 / 大屏 / 质控首页等共用）
DROP TABLE IF EXISTS lmn_ui_layout;

CREATE TABLE lmn_ui_layout (
	id CHAR(32) NOT NULL COMMENT '主键',
	layout_type VARCHAR(32) NOT NULL COMMENT 'BED_CARD / DASH_APP / QC_HOME 等',
	code VARCHAR(64) NOT NULL DEFAULT 'DEFAULT' COMMENT '同 scope 下布局编码',
	scope VARCHAR(16) NOT NULL COMMENT 'GLOBAL/WARD',
	ward_code VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'GLOBAL 时空串',
	name VARCHAR(100) NULL COMMENT '布局名称',
	is_default TINYINT NOT NULL DEFAULT 0 COMMENT '1 默认选中 / 0 否',
	layout_json LONGTEXT NOT NULL COMMENT '布局定义 JSON',
	version INT NOT NULL DEFAULT 1 COMMENT '布局版本号',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_ui_layout PRIMARY KEY (id),
	CONSTRAINT uk_lmn_ui_layout UNIQUE (layout_type, scope, ward_code, code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='通用 UI 布局 JSON（按 layout_type 区分）';
