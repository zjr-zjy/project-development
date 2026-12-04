-- enrollment 模块基线:选课记录表(角色 D)
-- 说明:(student_id, course_id) 联合唯一是重复选课的最终兜底;
-- 退课不物理删除,状态置为"已退"并记录退课时间,重新选课复用原记录;
-- 有效选课人数以 status='已选' 计数;跨模块不建数据库外键,student/course 一致性由应用层保证。
CREATE TABLE enrollment (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  student_id  BIGINT      NOT NULL COMMENT '学生主键,引用 student.id',
  course_id   BIGINT      NOT NULL COMMENT '课程主键,引用 course.id',
  status      VARCHAR(10) NOT NULL DEFAULT '已选' COMMENT '已选/已退',
  enroll_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近一次选课时间,重选时更新',
  drop_time   DATETIME    NULL COMMENT '退课时间,重选时清空',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_enrollment_student_course (student_id, course_id),
  KEY idx_enrollment_course_status (course_id, status),
  KEY idx_enrollment_student_status (student_id, status),
  CONSTRAINT ck_enrollment_status CHECK (status IN ('已选','已退'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
