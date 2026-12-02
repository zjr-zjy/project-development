-- shared 模块基线:登录账户表
-- 说明:failed_count、locked_until 为实现登录锁定(NFR-S-01)补充的字段;
-- display_name 用于接口返回 displayName 与账户列表展示关联姓名,为空时前端回退显示 username。
CREATE TABLE user_account (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  username      VARCHAR(50)  NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  role          VARCHAR(20)  NOT NULL COMMENT 'ADMIN/TEACHER/STUDENT',
  ref_id        BIGINT       NULL COMMENT 'student/teacher id',
  display_name  VARCHAR(50)  NULL COMMENT '显示名/关联姓名',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0禁用',
  failed_count  INT          NOT NULL DEFAULT 0,
  locked_until  DATETIME     NULL,
  last_login_at DATETIME     NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_account_username (username),
  KEY idx_account_role_ref (role, ref_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
