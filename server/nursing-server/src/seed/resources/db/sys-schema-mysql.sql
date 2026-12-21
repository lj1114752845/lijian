-- 职工账号与权限表 · MySQL 8。开发阶段先删后建。
-- 病人账号不做。科室/病区主数据在 lmn_sys_dept（空表起步，HIS DICT_SYNC / 手工维护）。
-- 审计：新建必填 create_*；修改必填 update_*（库列可空）。

DROP TABLE IF EXISTS lmn_app_notice_read;
DROP TABLE IF EXISTS lmn_app_notice_recipient;
DROP TABLE IF EXISTS lmn_app_notice;
DROP TABLE IF EXISTS lmn_app_release;
DROP TABLE IF EXISTS lmn_sys_login_log;
DROP TABLE IF EXISTS lmn_sys_refresh_token;
DROP TABLE IF EXISTS lmn_sys_user_scope;
DROP TABLE IF EXISTS lmn_sys_role_permission;
DROP TABLE IF EXISTS lmn_sys_user_role;
DROP TABLE IF EXISTS lmn_sys_permission;
DROP TABLE IF EXISTS lmn_sys_role;
DROP TABLE IF EXISTS lmn_sys_user;
DROP TABLE IF EXISTS lmn_sys_metadata;
DROP TABLE IF EXISTS lmn_sys_config;
DROP TABLE IF EXISTS lmn_sys_dept;

CREATE TABLE lmn_sys_dept (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	code VARCHAR(64) NOT NULL COMMENT '本地科室/病区编码，系统内唯一；数据范围、默认科室按此关联',
	his_code VARCHAR(64) NULL COMMENT 'HIS 科室编码；接 HIS 后按此同步',
	name VARCHAR(100) NOT NULL COMMENT '科室/病区名称',
	type VARCHAR(16) NOT NULL COMMENT 'DEPT 科室 / WARD 病区',
	parent_id BIGINT NULL COMMENT '上级科室；病区挂科室',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '0 停用 / 1 启用',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	remark VARCHAR(200) NULL COMMENT '备注',
	source VARCHAR(16) NOT NULL DEFAULT 'LOCAL' COMMENT 'LOCAL 手工维护 / HIS 同步',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_dept PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sys_dept_code UNIQUE (code),
	CONSTRAINT uk_lmn_sys_dept_his_code UNIQUE (his_code),
	CONSTRAINT ck_lmn_sys_dept_type CHECK (type IN ('DEPT', 'WARD')),
	CONSTRAINT ck_lmn_sys_dept_enabled CHECK (enabled IN (0, 1)),
	CONSTRAINT fk_lmn_sys_dept_parent FOREIGN KEY (parent_id) REFERENCES lmn_sys_dept (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='科室/病区主数据；本地维护，his_code 用于对接 HIS';

CREATE TABLE lmn_sys_metadata (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 有效 / 0 无效',
	category VARCHAR(64) NOT NULL COMMENT '类别编码',
	code VARCHAR(64) NOT NULL COMMENT '条目代码，类别内唯一',
	name VARCHAR(100) NOT NULL COMMENT '显示名称',
	unit VARCHAR(16) NULL COMMENT '单位',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	reserved1 TEXT NULL COMMENT '保留字段1；ADVERSE_EVENT_TYPE 存该类抽数 JSONata',
	reserved2 VARCHAR(500) NULL COMMENT '保留字段2',
	remark VARCHAR(500) NULL COMMENT '备注',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_metadata PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sys_metadata_cat_code UNIQUE (category, code),
	CONSTRAINT ck_lmn_sys_metadata_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='通用元数据字典（类别+代码）';

CREATE TABLE lmn_sys_config (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 有效 / 0 无效',
	cfg_group VARCHAR(64) NOT NULL COMMENT '配置组：HOSPITAL / TASK / VITAL / QC',
	cfg_key VARCHAR(64) NOT NULL COMMENT '配置键，组内唯一',
	cfg_value VARCHAR(1024) NULL COMMENT '配置值',
	name VARCHAR(100) NOT NULL COMMENT '显示名称',
	remark VARCHAR(256) NULL COMMENT '备注',
	sort_no INT NOT NULL DEFAULT 0 COMMENT '排序',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_config PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sys_config UNIQUE (cfg_group, cfg_key),
	CONSTRAINT ck_lmn_sys_config_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统业务配置（非字典）';

CREATE TABLE lmn_sys_user (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	emp_no VARCHAR(64) NOT NULL COMMENT '工号，登录名，全库唯一；与文书 create_by、signer_id 对齐',
	name VARCHAR(100) NOT NULL COMMENT '姓名',
	password_hash VARCHAR(128) NOT NULL COMMENT '密码哈希，不存明文',
	status TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用；内置超管禁止改为停用',
	reserved TINYINT NOT NULL DEFAULT 0 COMMENT '1 内置超管：权限始终全开，不可删除、停用、降权',
	phone VARCHAR(32) NULL COMMENT '手机号',
	job_title VARCHAR(64) NULL COMMENT '人事职务或职称，单值，如主管护师',
	email VARCHAR(128) NULL COMMENT '邮箱',
	avatar VARCHAR(512) NULL COMMENT '头像访问路径，如 /uploads/yyyyMMdd/...；对应 lmn_upload_resource',
	default_dept_id BIGINT NULL COMMENT '默认科室 id，关联 lmn_sys_dept；展示用',
	account_realm VARCHAR(16) NOT NULL DEFAULT 'CLINICAL' COMMENT '账号归属：CLINICAL 护理 / QC 质控 / PLAT 系统平台；决定可登录端与维护入口',
	source VARCHAR(16) NOT NULL DEFAULT 'LOCAL' COMMENT 'LOCAL 手工维护 / HIS 同步',
	last_login_time DATETIME NULL COMMENT '最近登录时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_user PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sys_user_emp_no UNIQUE (emp_no),
	CONSTRAINT ck_lmn_sys_user_status CHECK (status IN (0, 1)),
	CONSTRAINT ck_lmn_sys_user_reserved CHECK (reserved IN (0, 1)),
	CONSTRAINT ck_lmn_sys_user_account_realm CHECK (account_realm IN ('CLINICAL', 'QC', 'PLAT')),
	CONSTRAINT fk_lmn_sys_user_dept FOREIGN KEY (default_dept_id) REFERENCES lmn_sys_dept (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='职工账号（护士/医生/管理员），不是病人';

CREATE INDEX idx_lmn_sys_user_account_realm ON lmn_sys_user (account_realm);

CREATE TABLE lmn_sys_role (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	code VARCHAR(64) NOT NULL COMMENT '角色编码，如 NURSE、HEAD_NURSE、DOCTOR、ADMIN',
	name VARCHAR(100) NOT NULL COMMENT '显示名',
	domain VARCHAR(16) NOT NULL COMMENT '业务域：CLINICAL / QC / PLAT；与权限域一致，只挂同域权限',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	reserved TINYINT NOT NULL DEFAULT 0 COMMENT '1 内置角色：不允许停用、改权限、删除',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	remark VARCHAR(200) NULL COMMENT '备注',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_role PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sys_role_code UNIQUE (code),
	CONSTRAINT ck_lmn_sys_role_enabled CHECK (enabled IN (0, 1)),
	CONSTRAINT ck_lmn_sys_role_reserved CHECK (reserved IN (0, 1)),
	CONSTRAINT ck_lmn_sys_role_domain CHECK (domain IN ('CLINICAL', 'QC', 'PLAT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统角色（功能模板），不是人事职务';

CREATE INDEX idx_lmn_sys_role_domain ON lmn_sys_role (domain);

CREATE TABLE lmn_sys_permission (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	code VARCHAR(64) NOT NULL COMMENT '权限编码，如 beds:view',
	name VARCHAR(100) NOT NULL COMMENT '显示名',
	domain VARCHAR(16) NOT NULL COMMENT '业务域：CLINICAL 护理+大屏 / QC 护理质控 / PLAT 系统平台',
	type TINYINT NOT NULL COMMENT '1 菜单 / 2 按钮',
	parent_id BIGINT NULL COMMENT '父权限，顶级为空',
	path VARCHAR(200) NULL COMMENT '前端路由，按钮可空',
	icon VARCHAR(64) NULL COMMENT '菜单图标',
	sort_order INT NOT NULL DEFAULT 0 COMMENT '排序',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_permission PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sys_permission_code UNIQUE (code),
	CONSTRAINT ck_lmn_sys_permission_domain CHECK (domain IN ('CLINICAL', 'QC', 'PLAT')),
	CONSTRAINT ck_lmn_sys_permission_type CHECK (type IN (1, 2)),
	CONSTRAINT ck_lmn_sys_permission_enabled CHECK (enabled IN (0, 1)),
	CONSTRAINT fk_lmn_sys_permission_parent FOREIGN KEY (parent_id)
		REFERENCES lmn_sys_permission (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='权限点：菜单或按钮；domain 区分护理与质控，同一套用户体系';

CREATE INDEX idx_lmn_sys_permission_domain ON lmn_sys_permission (domain);

CREATE TABLE lmn_sys_user_role (
	user_id BIGINT NOT NULL COMMENT '职工',
	role_id BIGINT NOT NULL COMMENT '系统角色',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_user_role PRIMARY KEY (user_id, role_id),
	CONSTRAINT fk_lmn_sys_user_role_user FOREIGN KEY (user_id)
		REFERENCES lmn_sys_user (id) ON DELETE CASCADE,
	CONSTRAINT fk_lmn_sys_user_role_role FOREIGN KEY (role_id)
		REFERENCES lmn_sys_role (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户-角色，多对多';

CREATE TABLE lmn_sys_role_permission (
	role_id BIGINT NOT NULL COMMENT '系统角色',
	permission_id BIGINT NOT NULL COMMENT '权限点',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_role_permission PRIMARY KEY (role_id, permission_id),
	CONSTRAINT fk_lmn_sys_role_permission_role FOREIGN KEY (role_id)
		REFERENCES lmn_sys_role (id) ON DELETE CASCADE,
	CONSTRAINT fk_lmn_sys_role_permission_perm FOREIGN KEY (permission_id)
		REFERENCES lmn_sys_permission (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色-权限，多对多；用户不直接挂权限';

CREATE TABLE lmn_sys_user_scope (
	user_id BIGINT NOT NULL COMMENT '职工',
	scope_type VARCHAR(16) NOT NULL COMMENT 'DEPT 科室 / WARD 病区',
	scope_code VARCHAR(64) NOT NULL COMMENT '科室或病区 code，见 lmn_sys_dept',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_user_scope PRIMARY KEY (user_id, scope_type, scope_code),
	CONSTRAINT ck_lmn_sys_user_scope_type CHECK (scope_type IN ('DEPT', 'WARD')),
	CONSTRAINT fk_lmn_sys_user_scope_user FOREIGN KEY (user_id)
		REFERENCES lmn_sys_user (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='职工关联的病区/科室；看病人按此过滤。科室病区主数据见 lmn_sys_dept';

CREATE INDEX idx_lmn_sys_user_scope_code ON lmn_sys_user_scope (scope_type, scope_code);

CREATE TABLE lmn_sys_refresh_token (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	user_id BIGINT NOT NULL COMMENT '职工',
	token_hash VARCHAR(64) NOT NULL COMMENT '刷新令牌 SHA-256 十六进制',
	expires_at DATETIME NOT NULL COMMENT '过期时间',
	revoked TINYINT NOT NULL DEFAULT 0 COMMENT '1 已注销或已轮换',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_sys_refresh_token PRIMARY KEY (id),
	CONSTRAINT uk_lmn_sys_refresh_token_hash UNIQUE (token_hash),
	CONSTRAINT ck_lmn_sys_refresh_token_revoked CHECK (revoked IN (0, 1)),
	CONSTRAINT fk_lmn_sys_refresh_token_user FOREIGN KEY (user_id)
		REFERENCES lmn_sys_user (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='刷新令牌，哈希入库；过期或注销后夜间清理';

CREATE INDEX idx_lmn_sys_refresh_token_user ON lmn_sys_refresh_token (user_id, revoked);
CREATE INDEX idx_lmn_sys_refresh_token_expires ON lmn_sys_refresh_token (expires_at);

CREATE TABLE lmn_sys_login_log (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	user_id BIGINT NOT NULL COMMENT '职工',
	emp_no VARCHAR(64) NOT NULL COMMENT '工号快照',
	user_name VARCHAR(100) NOT NULL COMMENT '姓名快照',
	login_time DATETIME NOT NULL COMMENT '登录成功时间',
	client_ip VARCHAR(64) NULL COMMENT '客户端 IP（优先 X-Forwarded-For 首段）',
	forwarded_for VARCHAR(512) NULL COMMENT 'X-Forwarded-For 原文',
	user_agent VARCHAR(512) NULL COMMENT 'User-Agent，截断',
	device_type VARCHAR(16) NOT NULL COMMENT 'WEB/ANDROID/IOS/TABLET/UNKNOWN',
	client_channel VARCHAR(16) NOT NULL COMMENT 'WEB/APP/UNKNOWN',
	os_name VARCHAR(64) NULL COMMENT '操作系统解析',
	browser_name VARCHAR(64) NULL COMMENT '浏览器或运行时（Chrome/Safari/Flutter 等）',
	device_name VARCHAR(128) NULL COMMENT '设备名/机型（能解析则填）',
	CONSTRAINT pk_lmn_sys_login_log PRIMARY KEY (id),
	CONSTRAINT fk_lmn_sys_login_log_user FOREIGN KEY (user_id)
		REFERENCES lmn_sys_user (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='成功登录审计；失败不记；夜间清理超三个月';

CREATE INDEX idx_lmn_sys_login_log_time ON lmn_sys_login_log (login_time);
CREATE INDEX idx_lmn_sys_login_log_user ON lmn_sys_login_log (user_id, login_time);

-- 院内通知（护理顶栏；与 SSE 无关）
-- 正文一条；受众 ALL=全员可见 / LIST=仅 recipient；已读独立表。
CREATE TABLE lmn_app_notice (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	title VARCHAR(200) NOT NULL COMMENT '标题',
	content VARCHAR(1000) NULL COMMENT '正文',
	biz_type VARCHAR(32) NULL COMMENT '业务类型，如 QC_CHECK_START；手工广播可空',
	biz_ref_id VARCHAR(64) NULL COMMENT '业务主键，如检查计划 id',
	ward_code VARCHAR(64) NULL COMMENT '相关病区 code',
	plan_no VARCHAR(64) NULL COMMENT '展示用单号',
	scope VARCHAR(16) NOT NULL COMMENT 'ALL 全员 / WARD 病区 / LIST 指定收件人',
	level VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL 普通 / IMPORTANT 重要（客户端强制弹窗需确认）',
	screen_enabled TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否发往大屏；0 仅护士端可见',
	withdrawn_at DATETIME NULL COMMENT '撤回时间；非空即对客户端不可见',
	withdraw_by VARCHAR(64) NULL COMMENT '撤回人工号',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	CONSTRAINT pk_lmn_app_notice PRIMARY KEY (id),
	CONSTRAINT uk_lmn_app_notice_biz UNIQUE (biz_type, biz_ref_id),
	CONSTRAINT ck_lmn_app_notice_scope CHECK (scope IN ('ALL', 'WARD', 'LIST')),
	CONSTRAINT ck_lmn_app_notice_level CHECK (level IN ('NORMAL', 'IMPORTANT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='院内通知正文；全员/病区/指定人可见';

CREATE INDEX idx_lmn_app_notice_time ON lmn_app_notice (id);

CREATE INDEX idx_lmn_app_notice_ward ON lmn_app_notice (scope, ward_code, id);

CREATE TABLE lmn_app_notice_recipient (
	notice_id BIGINT NOT NULL COMMENT 'lmn_app_notice.id',
	emp_no VARCHAR(64) NOT NULL COMMENT '收件人工号',
	CONSTRAINT pk_lmn_app_notice_recipient PRIMARY KEY (notice_id, emp_no),
	CONSTRAINT fk_lmn_app_notice_recipient_n FOREIGN KEY (notice_id)
		REFERENCES lmn_app_notice (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='指定收件人（scope=LIST）；ALL 无行';

CREATE INDEX idx_lmn_app_notice_recipient_emp ON lmn_app_notice_recipient (emp_no, notice_id);

CREATE TABLE lmn_app_notice_read (
	notice_id BIGINT NOT NULL COMMENT 'lmn_app_notice.id',
	emp_no VARCHAR(64) NOT NULL COMMENT '已读人工号',
	read_at DATETIME NOT NULL COMMENT '已读时间',
	ack_at DATETIME NULL COMMENT '重要消息确认时间；普通消息恒空',
	CONSTRAINT pk_lmn_app_notice_read PRIMARY KEY (notice_id, emp_no),
	CONSTRAINT fk_lmn_app_notice_read_n FOREIGN KEY (notice_id)
		REFERENCES lmn_app_notice (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='通知已读回执';

CREATE INDEX idx_lmn_app_notice_read_emp ON lmn_app_notice_read (emp_no, notice_id);

-- 移动端 Android APK 发版（系统平台维护；App 公开拉取 latest）
CREATE TABLE lmn_app_release (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '自增主键',
	app_id VARCHAR(64) NOT NULL COMMENT 'mob_nur_qc / mobile_nursing',
	platform VARCHAR(16) NOT NULL DEFAULT 'ANDROID' COMMENT '先仅 ANDROID',
	version_name VARCHAR(32) NOT NULL COMMENT '展示版本号 1.0.1',
	version_code INT NOT NULL COMMENT '整数版本，App 比较用（对应 pubspec +N）',
	force_update TINYINT NOT NULL DEFAULT 0 COMMENT '1 强制更新不可跳过',
	apk_url VARCHAR(512) NOT NULL COMMENT '相对路径 /uploads/...',
	changelog VARCHAR(2000) NULL COMMENT '更新说明',
	published TINYINT NOT NULL DEFAULT 0 COMMENT '1 已发布可见 / 0 草稿',
	published_at DATETIME NULL COMMENT '最近发布时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_app_release PRIMARY KEY (id),
	CONSTRAINT uk_lmn_app_release_app_plat_code UNIQUE (app_id, platform, version_code),
	CONSTRAINT ck_lmn_app_release_platform CHECK (platform IN ('ANDROID')),
	CONSTRAINT ck_lmn_app_release_force CHECK (force_update IN (0, 1)),
	CONSTRAINT ck_lmn_app_release_published CHECK (published IN (0, 1)),
	CONSTRAINT ck_lmn_app_release_code CHECK (version_code > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
	COMMENT='移动端版本发布（Android APK）';

CREATE INDEX idx_lmn_app_release_latest ON lmn_app_release (app_id, platform, published, version_code);

-- 科室/病区：HIS DICT_SYNC 或手工维护（不进平台基线）。
-- 平台配置：restore/（gradlew exportPlatBaseline / restorePlatBaseline）；
-- createSheetTables 重建后强制 restorePlatBaseline。
