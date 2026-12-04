-- course 模块基线:课程档案、开课学期、容量与名额计数表(角色 C)
-- 说明:"课程编号 + 学期"为业务唯一键,同一课程编号可跨学期重复开课;
-- selected_count 为名额计数器,只允许通过 reserveSeat/releaseSeat 条件更新修改,管理端不可直接编辑;
-- 课程不物理删除,有历史数据的课程只能停用;teacher_id 不建跨模块外键,由应用层校验在职状态。
CREATE TABLE course (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  course_no      VARCHAR(20)  NOT NULL,
  name           VARCHAR(100) NOT NULL,
  credits        DECIMAL(3,1) NOT NULL COMMENT '学分 0.5~10,应用层校验下限',
  hours          INT          NOT NULL COMMENT '学时,正整数',
  category       VARCHAR(20)  NOT NULL COMMENT '必修/选修/限选,首期文本',
  semester       VARCHAR(20)  NOT NULL COMMENT '学期,如 2026-2027-1',
  capacity       INT          NOT NULL COMMENT '选课容量,正整数',
  selected_count INT          NOT NULL DEFAULT 0 COMMENT '已选人数计数器,仅供名额控制',
  teacher_id     BIGINT       NOT NULL COMMENT '任课教师,引用 teacher.id',
  status         VARCHAR(20)  NOT NULL DEFAULT '待开放' COMMENT '待开放/开放选课/已截止/已结课/停用',
  description    TEXT         NULL,
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_course_no_semester (course_no, semester),
  KEY idx_course_semester_status (semester, status),
  KEY idx_course_teacher (teacher_id),
  KEY idx_course_name (name),
  CONSTRAINT ck_course_credits CHECK (credits > 0 AND credits <= 10),
  CONSTRAINT ck_course_hours CHECK (hours > 0),
  CONSTRAINT ck_course_capacity CHECK (capacity > 0),
  CONSTRAINT ck_course_selected CHECK (selected_count >= 0 AND selected_count <= capacity),
  CONSTRAINT ck_course_status CHECK (status IN ('待开放','开放选课','已截止','已结课','停用'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
