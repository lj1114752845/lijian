-- 病人主数据与在院就诊 · MySQL 8。开发阶段先删后建，可整文件重跑。
-- 前缀 lmn_ = 立健自有。号段：medical_record_no(人/病案号) · his_visit_id(就诊流水) · cure_no(=HIS inpatientNo)

DROP TABLE IF EXISTS lmn_allergy;
DROP TABLE IF EXISTS lmn_visit_risk;
DROP TABLE IF EXISTS lmn_visit_staff;
DROP TABLE IF EXISTS lmn_visit;
DROP TABLE IF EXISTS lmn_patient;

CREATE TABLE lmn_patient (
	patient_id VARCHAR(64) NOT NULL COMMENT 'HIS 患者主索引，与 lmn_sheet_record.patient_id 对齐',
	medical_record_no VARCHAR(64) NULL COMMENT '病案号 medicalRecordNo；人跨次住院常不变',
	name VARCHAR(100) NOT NULL COMMENT '姓名',
	sex VARCHAR(8) NULL COMMENT '性别原文，如 男/女；以 HIS 为准',
	sex_code VARCHAR(8) NULL COMMENT '性别码：可存 HIS 1|2|9 或院内 M/F，由同步层约定',
	birth_date DATE NULL COMMENT '出生日期；有则优先用其算年龄',
	age_text VARCHAR(32) NULL COMMENT '年龄展示串（同步快照，如 45岁）；无生日时用',
	phone VARCHAR(32) NULL COMMENT '联系电话',
	id_no VARCHAR(32) NULL COMMENT '证件号；敏感，按院权限控制是否同步',
	sensitivity VARCHAR(500) NULL COMMENT '过敏信息摘要；结构化见 lmn_allergy',
	ext_properties LONGTEXT NULL COMMENT '扩展 JSON，对方特有杂项',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_patient PRIMARY KEY (patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者主索引（人）；跨多次住院不变';

CREATE INDEX idx_lmn_patient_mrn ON lmn_patient (medical_record_no);

CREATE TABLE lmn_visit (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地就诊主键；lmn_sheet_record.visit_id 可存此 id 的字符串',
	patient_id VARCHAR(64) NOT NULL COMMENT '患者主索引',
	his_visit_id VARCHAR(64) NULL COMMENT 'HIS visitId；有则与对方对齐（勿与 visit_sq_no 混用）',
	cure_no VARCHAR(64) NOT NULL COMMENT '护理业务主键；对接映射自 HIS inpatientNo（住院业务号）',
	visit_sq_no VARCHAR(64) NULL COMMENT 'HIS 模拟器 visitSqNo 就诊流水；独立列，勿默认等于 cure_no',
	visit_type_code VARCHAR(32) NULL COMMENT '就诊类型码：门诊/住院/体检等',
	visit_type_name VARCHAR(64) NULL COMMENT '就诊类型名称',
	status VARCHAR(32) NOT NULL COMMENT '就诊状态：存 lmn_sys_metadata(VISIT_STATUS).code',
	dept_code VARCHAR(64) NULL COMMENT '入院/当前科室编码，对齐 lmn_sys_dept.his_code 或 code',
	dept_name VARCHAR(100) NULL COMMENT '科室名称快照',
	ward_code VARCHAR(64) NULL COMMENT '病区编码，对齐 lmn_sys_dept.his_code',
	ward_name VARCHAR(100) NULL COMMENT '病区名称快照',
	bed_no VARCHAR(32) NULL COMMENT '当前床号；转床直接更新本列',
	room_no VARCHAR(32) NULL COMMENT '房间号（HIS 有则落）',
	in_time DATETIME NULL COMMENT '入院时间',
	out_time DATETIME NULL COMMENT '出院时间；在院可空',
	ward_in_time DATETIME NULL COMMENT '入病区时间',
	in_diag VARCHAR(500) NULL COMMENT '入院诊断',
	in_diag_code VARCHAR(32) NULL COMMENT '入院诊断 ICD 等编码',
	main_diag VARCHAR(500) NULL COMMENT '主诊断',
	main_diag_code VARCHAR(32) NULL COMMENT '主诊断 ICD 等编码',
	admit_source VARCHAR(32) NULL COMMENT '入院途径/来源原文',
	insurance_type VARCHAR(64) NULL COMMENT '费别/医保类型',
	nurse_level VARCHAR(32) NULL COMMENT '护理等级：存 lmn_sys_metadata(NURSE_LEVEL).code',
	danger_level VARCHAR(32) NULL COMMENT '病危/病重等',
	duty_doctor_emp_no VARCHAR(64) NULL COMMENT '责医工号；HIS 当前镜像',
	duty_doctor_name VARCHAR(100) NULL COMMENT '责医姓名快照',
	duty_nurse_emp_no VARCHAR(64) NULL COMMENT '责护工号；HIS 当前镜像',
	duty_nurse_name VARCHAR(100) NULL COMMENT '责护姓名快照',
	diet_code VARCHAR(32) NULL COMMENT '饮食编码（HIS 有则落）',
	diet_name VARCHAR(64) NULL COMMENT '饮食名称快照',
	risk_tags VARCHAR(200) NULL COMMENT '床位卡风险小标拼接快照；结构化见 lmn_visit_risk',
	visit_times INT NULL COMMENT 'HIS 第几次住院快照',
	his_sync_time DATETIME NULL COMMENT '最近一次从 HIS 同步时间',
	ext_properties LONGTEXT NULL COMMENT '扩展 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_visit PRIMARY KEY (id),
	CONSTRAINT ck_lmn_visit_danger_level CHECK (danger_level IN ('DANGER', 'SERIOUS')),
	CONSTRAINT fk_lmn_visit_patient FOREIGN KEY (patient_id)
		REFERENCES lmn_patient (patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='一次住院/就诊；床位卡一行主要来自本表+主表；责医责护为当前镜像';

CREATE INDEX idx_lmn_visit_patient ON lmn_visit (patient_id);
CREATE UNIQUE INDEX uk_lmn_visit_cure ON lmn_visit (cure_no);
CREATE UNIQUE INDEX uk_lmn_visit_his ON lmn_visit (his_visit_id);
CREATE INDEX idx_lmn_visit_ward_bed ON lmn_visit (ward_code, status, bed_no);
/** 床卡过程先按在院 status 预筛再匹配病区；与 idx_lmn_visit_ward_bed 互补。 */
CREATE INDEX idx_lmn_visit_status_ward ON lmn_visit (status, ward_code, bed_no);
CREATE INDEX idx_lmn_visit_dept ON lmn_visit (dept_code, status);

CREATE TABLE lmn_visit_risk (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
	visit_id BIGINT NOT NULL COMMENT '就诊 ID',
	tag_code VARCHAR(32) NOT NULL COMMENT '风险标签编码',
	tag_name VARCHAR(64) NULL COMMENT '风险标签名称',
	source VARCHAR(32) NULL COMMENT '来源：当前恒为 SHEET（规则产物）；uk(visit_id,tag_code) 决定同一标签只存一条',
	ext_properties LONGTEXT NULL COMMENT '扩展属性 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_visit_risk PRIMARY KEY (id),
	CONSTRAINT uk_lmn_visit_risk UNIQUE (visit_id, tag_code),
	CONSTRAINT fk_lmn_visit_risk_visit FOREIGN KEY (visit_id)
		REFERENCES lmn_visit (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='就诊风险标签明细';

CREATE INDEX idx_lmn_visit_risk_visit ON lmn_visit_risk (visit_id);

-- 过敏史（人级主档；同时挂病案号+本次 cure_no 便于查询与来源追溯）
CREATE TABLE lmn_allergy (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
	patient_id VARCHAR(64) NULL COMMENT '有则关联主索引',
	medical_record_no VARCHAR(64) NOT NULL COMMENT '病案号；跨次住院查过敏主键之一',
	cure_no VARCHAR(64) NOT NULL COMMENT '写入时的住院业务号（来源就诊）；下次入院仍用 medical_record_no 查',
	allergen_code VARCHAR(64) NOT NULL COMMENT '过敏原编码',
	allergen_name VARCHAR(200) NOT NULL COMMENT '过敏原名称',
	allergy_type VARCHAR(32) NULL COMMENT 'DRUG/FOOD/OTHER',
	reaction VARCHAR(500) NULL COMMENT '过敏反应描述',
	severity_code VARCHAR(16) NULL COMMENT '严重程度编码',
	severity_name VARCHAR(32) NULL COMMENT '严重程度名称',
	recorded_time DATETIME NULL COMMENT '登记时间',
	source VARCHAR(32) NULL COMMENT 'HIS / MANUAL',
	status TINYINT NOT NULL DEFAULT 1 COMMENT '1有效 0作废',
	ext_properties LONGTEXT NULL COMMENT '扩展属性 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_allergy PRIMARY KEY (id),
	CONSTRAINT uk_lmn_allergy UNIQUE (medical_record_no, allergen_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='过敏史主档；≠皮试';

CREATE INDEX idx_lmn_allergy_cure ON lmn_allergy (cure_no);
CREATE INDEX idx_lmn_allergy_patient ON lmn_allergy (patient_id);
CREATE INDEX idx_lmn_allergy_mrn_status ON lmn_allergy (medical_record_no, status);
CREATE INDEX idx_lmn_allergy_cure_status ON lmn_allergy (cure_no, status);
