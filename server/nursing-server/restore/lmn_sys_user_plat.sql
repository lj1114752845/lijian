-- =============================================================================
-- 还原：平台账号 PLAT/reserved（2026-11-23 11:13:42）
-- user=1 role_link=1 scope=0
-- default_dept_id 固定 NULL（科室不进平台基线）
-- =============================================================================
SET NAMES utf8mb4;
SET time_zone = '+08:00';

START TRANSACTION;

DELETE s FROM lmn_sys_user_scope s
INNER JOIN lmn_sys_user u ON u.id = s.user_id
WHERE u.reserved = 1 OR u.account_realm = 'PLAT';
DELETE ur FROM lmn_sys_user_role ur
INNER JOIN lmn_sys_user u ON u.id = ur.user_id
WHERE u.reserved = 1 OR u.account_realm = 'PLAT';
DELETE FROM lmn_sys_user WHERE reserved = 1 OR account_realm = 'PLAT';

INSERT INTO lmn_sys_user (emp_no, name, password_hash, status, reserved, phone, job_title, email, avatar, default_dept_id, account_realm, source, create_time, create_by, create_name) VALUES ('Admin', '系统管理员', '$2a$10$6OqtS0YzOtZMYa0A6YrkjeJdcuaG42Fxu/UgyqlMnegccxsmxjtF6', 1, 1, NULL, NULL, NULL, NULL, NULL, 'PLAT', 'LOCAL', CURRENT_TIMESTAMP, 'SYSTEM', '平台基线');

INSERT INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name) SELECT u.id, r.id, CURRENT_TIMESTAMP, 'SYSTEM', '平台基线' FROM lmn_sys_user u, lmn_sys_role r WHERE u.emp_no = 'Admin' AND r.code = 'ADMIN';


COMMIT;
