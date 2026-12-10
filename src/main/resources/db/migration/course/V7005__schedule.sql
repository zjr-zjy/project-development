-- C-11 排课表(角色 C,course 模块,实施方案 §2.2 定稿编号 V7005):
-- 挂一期 course.id 作教学班锚点,星期 1~7、节次 1~10(拍板口径)、周次表达式、场地编号。
-- 冲突兜底分工:唯一键 uk_schedule_slot 仅拦截"完全相同"的排课行(同场地同学期同星期同起始节次同周次串),
-- 周次交叉重叠(如 1-8 与 8-18 在第 8 周重叠)与节次区间交叉、教师时间冲突由应用层按周集合判定(ScheduleService);
-- semester 为 course.semester 冗余列,按学期过滤高频,二者以应用层一致写入保证;
-- venue_id 关联同模块 venue.venue_id(V7002),course_id 关联 course.id,均不设外键,应用层校验。

CREATE TABLE course_schedule (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  course_id     BIGINT      NOT NULL COMMENT '教学班锚点,关联 course.id',
  semester      VARCHAR(20) NOT NULL COMMENT '学期码,course.semester 冗余列',
  day_of_week   TINYINT     NOT NULL COMMENT '星期一~星期日 1~7',
  section_start TINYINT     NOT NULL COMMENT '起始节次 1~10',
  section_end   TINYINT     NOT NULL COMMENT '结束节次 1~10,须不小于起始节次',
  weeks         VARCHAR(100) NOT NULL COMMENT '周次表达式,如 1-16 或 1-8,10-16,范围受学期主数据教学周数约束',
  venue_id      CHAR(8)     NOT NULL COMMENT '场地编号,关联 venue.venue_id',
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_schedule_slot (venue_id, semester, day_of_week, section_start, weeks),
  KEY idx_schedule_course (course_id),
  KEY idx_schedule_semester (semester),
  CONSTRAINT ck_schedule_day CHECK (day_of_week BETWEEN 1 AND 7),
  CONSTRAINT ck_schedule_section CHECK (section_start BETWEEN 1 AND 10 AND section_end BETWEEN 1 AND 10)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
