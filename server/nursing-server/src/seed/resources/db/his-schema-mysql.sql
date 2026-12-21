-- HIS 同步域 · MySQL 8。业务镜像表前缀 his_；入站/出站流水 lmn_his_*_log。
-- 与护理自有表（lmn_*）同库分域；出口可聚合。隔离暂不建表。

DROP TABLE IF EXISTS lmn_his_outbound_log;
DROP TABLE IF EXISTS his_lab_result_item;
DROP TABLE IF EXISTS his_lab_report;
DROP TABLE IF EXISTS his_exam_report;
DROP TABLE IF EXISTS his_order;
DROP TABLE IF EXISTS lmn_his_inbound_log;

CREATE TABLE lmn_his_inbound_log (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
	message_id VARCHAR(128) NOT NULL COMMENT '标准 IntegrationMessage.messageId，消息幂等键',
	direction VARCHAR(16) NOT NULL COMMENT '消息方向，入站只接收 IN',
	message_kind VARCHAR(16) NOT NULL COMMENT 'EVENT/COMMAND',
	category VARCHAR(64) NOT NULL COMMENT '标准 category',
	action VARCHAR(128) NOT NULL COMMENT '标准 action',
	contract_version INT NOT NULL COMMENT '标准契约版本',
	aggregate_type VARCHAR(64) NOT NULL COMMENT '聚合类型',
	aggregate_id VARCHAR(128) NOT NULL COMMENT '聚合 ID',
	subject_key VARCHAR(128) NULL COMMENT 'visitNo/patientId/aggregateId 病人定位键',
	hospital_code VARCHAR(64) NULL COMMENT '医院编码',
	request_id VARCHAR(128) NULL COMMENT 'HTTP 请求追踪，可空',
	payload_json LONGTEXT NULL COMMENT '标准 IntegrationMessage JSON',
	process_status VARCHAR(32) NOT NULL DEFAULT 'RECEIVED' COMMENT 'RECEIVED/APPLIED/RULE_ONLY/DUPLICATE/REJECTED/FAILED',
	error_message VARCHAR(500) NULL COMMENT '失败短摘要（类名+message，非全量堆栈）',
	received_at DATETIME NOT NULL COMMENT '接收时间',
	processed_at DATETIME NULL COMMENT '处理完成时间',
	CONSTRAINT pk_lmn_his_inbound_log PRIMARY KEY (id),
	CONSTRAINT uk_lmn_his_inbound_log UNIQUE (message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='HIS 标准入站流水（报文审计与幂等）；夜间按 received_at 清理';

CREATE INDEX idx_lmn_his_inbound_log_code ON lmn_his_inbound_log (category, action, received_at);
CREATE INDEX idx_lmn_his_inbound_log_received ON lmn_his_inbound_log (received_at);

CREATE TABLE his_order (
	his_order_id VARCHAR(64) NOT NULL COMMENT 'HIS 医嘱 ID',
	combo_id VARCHAR(64) NULL COMMENT '成组给药（一组液体）；审嘱/配伍/展示按此成块',
	combo_seq INT NULL COMMENT '组内顺序',
	recipe_id VARCHAR(64) NULL COMMENT '处方号（发药/收费对照，可空）',
	recipe_seq VARCHAR(64) NULL COMMENT '处方内流水，可空',
	patient_id VARCHAR(64) NULL COMMENT '患者主索引',
	his_visit_id VARCHAR(64) NULL COMMENT 'HIS 就诊号',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
	order_class VARCHAR(32) NOT NULL COMMENT 'DRUG/CARE/LAB/EXAM/...',
	long_temp_flag VARCHAR(8) NULL COMMENT 'LONG/TEMP',
	order_control VARCHAR(8) NULL COMMENT 'NW/SC/XO/DC/CA',
	order_status VARCHAR(32) NULL COMMENT 'NEW/VERIFIED/STOPPED/...',
	item_code VARCHAR(64) NULL COMMENT '项目编码',
	item_name VARCHAR(200) NULL COMMENT '项目名称',
	dose VARCHAR(64) NULL COMMENT '剂量',
	dose_unit VARCHAR(32) NULL COMMENT '剂量单位',
	freq_code VARCHAR(32) NULL COMMENT '频次编码',
	freq_name VARCHAR(64) NULL COMMENT '频次名称',
	route_code VARCHAR(32) NULL COMMENT '给药途径编码',
	route_name VARCHAR(64) NULL COMMENT '给药途径名称',
	start_time DATETIME NULL COMMENT '医嘱执行开始时间',
	stop_time DATETIME NULL COMMENT '医嘱停止时间',
	order_time DATETIME NULL COMMENT '开立时间',
	verify_time DATETIME NULL COMMENT '核对时间',
	doctor_id VARCHAR(64) NULL COMMENT '开立医生工号',
	doctor_name VARCHAR(100) NULL COMMENT '开立医生姓名',
	verify_nurse_id VARCHAR(64) NULL COMMENT '核对护士工号',
	verify_nurse_name VARCHAR(100) NULL COMMENT '核对护士姓名',
	apply_no VARCHAR(64) NULL COMMENT '检验/检查申请单号',
	apply_status VARCHAR(16) NULL COMMENT '申请展示态（adapter归一）：APPLIED/SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED',
	apply_status_raw VARCHAR(16) NULL COMMENT '申请状态原始码（HIRP012/003/011），供查阅',
	specimen_type VARCHAR(64) NULL COMMENT '标本类型',
	blood_component VARCHAR(64) NULL COMMENT '血液成分',
	skin_test_required TINYINT NULL DEFAULT 0 COMMENT '是否需皮试：1 是 / 0 否',
	skin_test_result VARCHAR(32) NULL COMMENT '皮试结果',
	qty DECIMAL(18,4) NULL COMMENT '数量',
	qty_unit VARCHAR(32) NULL COMMENT '数量单位',
	remark VARCHAR(500) NULL COMMENT '备注',
	ext_properties LONGTEXT NULL COMMENT '扩展属性 JSON',
	review_status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '护理审嘱：PENDING/APPROVED/REJECTED（非 HIS verify_*）',
	review_time DATETIME NULL COMMENT '复核时间',
	reviewer_id VARCHAR(64) NULL COMMENT '审嘱护士工号',
	reviewer_name VARCHAR(100) NULL COMMENT '复核人姓名',
	review_remark VARCHAR(500) NULL COMMENT '退回原因等',
	review_outbound_request_id VARCHAR(128) NULL COMMENT '最近一次 ORDER_REVIEW 出站 request_id',
	review_changed TINYINT NOT NULL DEFAULT 0 COMMENT '已审后HIS改开立内容，需护士重审',
	review_prior_item VARCHAR(200) NULL COMMENT '变更前项目名（知情：原A现B）',
	pharm_review_status VARCHAR(16) NULL COMMENT '药师审方：PENDING/APPROVED/REJECTED；空=未推',
	his_sync_time DATETIME NULL COMMENT 'HIS 同步时间',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_his_order PRIMARY KEY (his_order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='HIS 医嘱';

CREATE INDEX idx_his_order_cure ON his_order (cure_no, order_status);
CREATE INDEX idx_his_order_combo ON his_order (cure_no, combo_id);
CREATE INDEX idx_his_order_recipe ON his_order (recipe_id);
CREATE INDEX idx_his_order_apply ON his_order (apply_no);
CREATE INDEX idx_his_order_visit ON his_order (his_visit_id);
CREATE INDEX idx_his_order_review ON his_order (cure_no, review_status, order_time);


CREATE TABLE his_lab_report (
	report_id VARCHAR(64) NOT NULL COMMENT '检验报告 ID',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
	apply_no VARCHAR(64) NULL COMMENT '申请单号',
	his_order_id VARCHAR(64) NULL COMMENT 'HIS 医嘱 ID',
	report_time DATETIME NULL COMMENT '报告时间',
	lab_doctor_id VARCHAR(64) NULL COMMENT '检验医生工号',
	lab_doctor_name VARCHAR(100) NULL COMMENT '检验医生姓名',
	source_system VARCHAR(32) NULL COMMENT 'LIS',
	source_url VARCHAR(1000) NULL COMMENT '报告资源URL/PDF（院内域名，LI0046 sourceUrl），供预览不存图像',
	ext_properties LONGTEXT NULL COMMENT '扩展属性 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_his_lab_report PRIMARY KEY (report_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='检验报告头';

CREATE INDEX idx_his_lab_report_cure ON his_lab_report (cure_no);
CREATE INDEX idx_his_lab_report_apply ON his_lab_report (apply_no);

CREATE TABLE his_lab_result_item (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
	report_id VARCHAR(64) NOT NULL COMMENT '检验报告 ID',
	item_code VARCHAR(64) NULL COMMENT '检验项编码',
	item_name VARCHAR(200) NULL COMMENT '检验项名称',
	result_value VARCHAR(200) NULL COMMENT '结果值',
	result_unit VARCHAR(32) NULL COMMENT '结果单位',
	ref_range VARCHAR(64) NULL COMMENT '参考范围',
	abnormal_flag VARCHAR(16) NULL COMMENT '异常标志',
	ext_properties LONGTEXT NULL COMMENT '扩展属性 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	CONSTRAINT pk_his_lab_result_item PRIMARY KEY (id)
	-- 逻辑关联 his_lab_report(report_id)：应用层 replaceLabItems 先删后插维护完整性，
	-- 按审查规则「非必要不物理外键」移除 FK，保留 idx_his_lab_result_report 索引。
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='检验结果明细';

CREATE INDEX idx_his_lab_result_report ON his_lab_result_item (report_id);

CREATE TABLE his_exam_report (
	report_id VARCHAR(64) NOT NULL COMMENT '检查报告 ID',
	cure_no VARCHAR(64) NOT NULL COMMENT '诊疗号',
	apply_no VARCHAR(64) NULL COMMENT '申请单号',
	exam_code VARCHAR(64) NULL COMMENT '检查项目编码',
	exam_name VARCHAR(200) NULL COMMENT '检查项目名称',
	findings TEXT NULL COMMENT '影像所见',
	conclusion TEXT NULL COMMENT '检查结论',
	report_time DATETIME NULL COMMENT '报告时间',
	report_doctor_id VARCHAR(64) NULL COMMENT '报告医生工号',
	report_doctor_name VARCHAR(100) NULL COMMENT '报告医生姓名',
	source_system VARCHAR(32) NULL COMMENT 'PACS/RIS',
	report_image_url VARCHAR(1000) NULL COMMENT '报告图像位置URL（院内域名，CI0064 reportImageUrl），供预览不存图像',
	image_no VARCHAR(64) NULL COMMENT '影像唯一号（CI0064 imageNo）',
	ext_properties LONGTEXT NULL COMMENT '扩展属性 JSON',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_his_exam_report PRIMARY KEY (report_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='检查报告';

CREATE INDEX idx_his_exam_report_cure ON his_exam_report (cure_no);

-- 护理 → adapter → HIS 投递审计；重试只能由原业务动作以相同 messageId 重新提交。
CREATE TABLE lmn_his_outbound_log (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
	request_id VARCHAR(255) NOT NULL COMMENT '标准消息 messageId / 业务幂等键',
	category VARCHAR(64) NOT NULL COMMENT '标准 category',
	action VARCHAR(128) NOT NULL COMMENT '标准 action，允许医院自定义步骤',
	path VARCHAR(256) NULL COMMENT 'adapter 实际调用的 HIS 路径',
	status VARCHAR(32) NOT NULL COMMENT 'PENDING/SUCCESS/DUPLICATE/FAILED/UNSUPPORTED',
	request_json LONGTEXT NULL COMMENT '标准 IntegrationMessage JSON',
	response_json LONGTEXT NULL COMMENT 'HIS 原始应答体',
	error_msg VARCHAR(500) NULL COMMENT '错误短摘要',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	update_time DATETIME NULL COMMENT '最后更新时间',
	CONSTRAINT pk_lmn_his_outbound_log PRIMARY KEY (id),
	CONSTRAINT uk_lmn_his_outbound_log UNIQUE (request_id, category, action)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='护理出站投递审计流水';

CREATE INDEX idx_lmn_his_outbound_status ON lmn_his_outbound_log (category, action, status, create_time);
CREATE INDEX idx_lmn_his_outbound_create ON lmn_his_outbound_log (create_time);
