-- teacher 模块基线:教师档案、职称院系与任教资格表(角色 B)
-- 说明:工号唯一且不可修改由应用层强制;status 仅允许 在职/停用,停用教师不出现在任课候选列表;
-- qualification 为任教范围文本说明,首期不做课程级强校验。
CREATE TABLE teacher (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  teacher_no    VARCHAR(20)  NOT NULL,
  name          VARCHAR(50)  NOT NULL,
  gender        CHAR(1)      NOT NULL COMMENT '男/女',
  title         VARCHAR(50)  NULL,
  department    VARCHAR(100) NOT NULL,
  qualification VARCHAR(200) NULL,
  phone         VARCHAR(20)  NULL,
  email         VARCHAR(100) NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT '在职' COMMENT '在职/停用',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_teacher_no (teacher_no),
  KEY idx_teacher_department (department),
  KEY idx_teacher_status (status),
  CONSTRAINT ck_teacher_status CHECK (status IN ('在职','停用'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
