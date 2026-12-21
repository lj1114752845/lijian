-- 医疗组 · MySQL 8。开发阶段可先删后建。
-- --
-- 设计要点：
-- 1) 医疗组挂病区（ward_code）；成员须属该病区（应用层校验）。
-- 2) 一人可多组；组内成员 UNIQUE(team_id, user_id)。
-- 3) user_id 软关联 lmn_sys_user.id，不加 FK，避免跨模块删建顺序问题。
-- 4) 成员 → 组：同模块内 FK + ON DELETE CASCADE。
-- 5) 审计：新建必填 create_*；修改必填 update_*（库列可空）。

DROP TABLE IF EXISTS lmn_med_team_member;
DROP TABLE IF EXISTS lmn_med_team;

CREATE TABLE lmn_med_team (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	code VARCHAR(64) NOT NULL COMMENT '医疗组编码',
	name VARCHAR(100) NOT NULL COMMENT '医疗组名称',
	ward_code VARCHAR(64) NOT NULL COMMENT '所属病区，对齐 lmn_sys_dept.his_code 或 code，软关联',
	enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
	remark VARCHAR(500) NULL COMMENT '备注',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_med_team PRIMARY KEY (id),
	CONSTRAINT uk_lmn_med_team_code UNIQUE (code),
	CONSTRAINT ck_lmn_med_team_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医疗组挂病区；成员须属该病区；一人可多组';

CREATE INDEX idx_lmn_med_team_ward ON lmn_med_team (ward_code, enabled);

CREATE TABLE lmn_med_team_member (
	id BIGINT NOT NULL AUTO_INCREMENT COMMENT '本地主键',
	team_id BIGINT NOT NULL COMMENT '所属医疗组',
	user_id BIGINT NOT NULL COMMENT '对齐 lmn_sys_user.id，软关联，无 FK',
	create_time DATETIME NOT NULL COMMENT '创建时间',
	create_by VARCHAR(64) NOT NULL COMMENT '创建人工号',
	create_name VARCHAR(100) NOT NULL COMMENT '创建人姓名',
	update_time DATETIME NULL COMMENT '最后更新时间',
	update_by VARCHAR(64) NULL COMMENT '更新人工号',
	update_name VARCHAR(100) NULL COMMENT '更新人姓名',
	CONSTRAINT pk_lmn_med_team_member PRIMARY KEY (id),
	CONSTRAINT uk_lmn_med_team_member UNIQUE (team_id, user_id),
	CONSTRAINT fk_lmn_med_team_member_team FOREIGN KEY (team_id)
		REFERENCES lmn_med_team (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医疗组成员';

CREATE INDEX idx_lmn_med_team_member_user ON lmn_med_team_member (user_id);
