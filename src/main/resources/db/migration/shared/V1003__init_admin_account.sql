-- 初始管理员账户:仅用于首次部署。
-- 初始密码的明文不进入任何文档与代码仓库(由管理员通过安全渠道获知),部署后必须立即修改。
INSERT INTO user_account (username, password_hash, role, display_name, status)
VALUES ('admin', '$2a$10$n2.0D/2nCFkCdVjOtbKXyOld6IPV9ASrx1x6VQUkqflckwIsfv8n2', 'ADMIN', '系统管理员', 1);
