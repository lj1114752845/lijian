-- 通用上传资源 · MySQL 8。开发阶段先删后建。
DROP TABLE IF EXISTS lmn_upload_resource;

CREATE TABLE lmn_upload_resource (
	id CHAR(32) NOT NULL COMMENT '时间有序 UUID',
	category VARCHAR(32) NOT NULL COMMENT '类别：USER_AVATAR / DASH_EDU 等',
	file_name VARCHAR(255) NOT NULL COMMENT '原始文件名',
	content_type VARCHAR(128) NOT NULL COMMENT 'MIME，如 image/jpeg、video/mp4',
	size_bytes BIGINT NOT NULL COMMENT '字节数',
	storage_path VARCHAR(512) NOT NULL COMMENT '相对 nursing.upload.dir 的路径',
	url VARCHAR(512) NOT NULL COMMENT '对外访问路径，如 /uploads/yyyyMMdd/文件名',
	ward_code VARCHAR(64) NULL COMMENT '可选病区编码；大屏宣教等可按病区过滤',
	sha256 CHAR(64) NULL COMMENT '可选内容摘要',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	CONSTRAINT pk_lmn_upload_resource PRIMARY KEY (id),
	UNIQUE KEY uk_upload_url (url),
	KEY idx_upload_category_time (category, create_time),
	KEY idx_upload_category_ward (category, ward_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='通用上传资源元数据；文件落盘，按 category 区分模块';
