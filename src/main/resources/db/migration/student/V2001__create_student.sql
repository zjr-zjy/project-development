-- student 模块基线:学生档案与学籍状态表(角色 B)
-- 说明:学号唯一且不可修改由应用层强制;status 仅允许 在读/休学/退学/毕业,仅"在读"可选课;
-- 班级、专业首期使用文本;不建跨模块外键,一致性由应用层保证。
CREATE TABLE student (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  student_no  VARCHAR(20)  NOT NULL,
  name        VARCHAR(50)  NOT NULL,
  gender      CHAR(1)      NOT NULL COMMENT '男/女',
  class_name  VARCHAR(50)  NOT NULL,
  major       VARCHAR(100) NOT NULL,
  grade_year  SMALLINT     NOT NULL COMMENT '4位入学年份',
  phone       VARCHAR(20)  NULL,
  email       VARCHAR(100) NULL,
  status      VARCHAR(20)  NOT NULL DEFAULT '在读' COMMENT '在读/休学/退学/毕业',
  enroll_date DATE         NOT NULL,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_student_no (student_no),
  KEY idx_student_class (class_name),
  KEY idx_student_major (major),
  KEY idx_student_status (status),
  CONSTRAINT ck_student_status CHECK (status IN ('在读','休学','退学','毕业'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
