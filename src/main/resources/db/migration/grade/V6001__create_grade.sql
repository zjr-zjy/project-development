-- grade 模块基线:成绩表(角色 E)
-- 说明:成绩记录只能由选课成功事件初始化,enrollment_id 唯一对应选课记录,无手工新增入口;
-- 发布口径(经管理员确认):发布以 published_at 标记,状态保留原值,不再流转"已发布";
-- 缺考/缓考由教师显式标记,必须有成绩记录但不参与绩点;
-- recorded_by 引用教师、不建跨模块外键,一致性由应用层保证;
-- updated_at 作为批量保存乐观锁依据(E-04)。
CREATE TABLE grade (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  enrollment_id BIGINT       NOT NULL COMMENT '选课记录主键,引用 enrollment.id,唯一',
  student_id    BIGINT       NOT NULL COMMENT '学生主键,引用 student.id,冗余便于查询',
  course_id     BIGINT       NOT NULL COMMENT '课程主键,引用 course.id,冗余便于查询',
  score         DECIMAL(5,2) NULL COMMENT '百分制成绩 0~100,待录入/缺考/缓考为 NULL',
  grade_point   DECIMAL(3,2) NULL COMMENT '绩点 0~4.0,由 score 换算,缺考/缓考不参与为 NULL',
  status        VARCHAR(20)  NOT NULL DEFAULT '待录入' COMMENT '待录入/已录入/缺考/缓考,发布以 published_at 标记',
  recorded_by   BIGINT       NULL COMMENT '录入教师主键,引用 teacher.id',
  recorded_at   DATETIME     NULL COMMENT '最近一次录入时间',
  published_at  DATETIME     NULL COMMENT '发布时间,NULL=未发布',
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间,乐观锁依据',
  PRIMARY KEY (id),
  UNIQUE KEY uk_grade_enrollment (enrollment_id),
  KEY idx_grade_student_course (student_id, course_id),
  KEY idx_grade_course (course_id),
  KEY idx_grade_status (status),
  CONSTRAINT ck_grade_score CHECK
    (score IS NULL OR (score >= 0 AND score <= 100)),
  CONSTRAINT ck_grade_point CHECK
    (grade_point IS NULL OR
     (grade_point >= 0 AND grade_point <= 4.0)),
  CONSTRAINT ck_grade_status CHECK (status IN
    ('待录入','已录入','缺考','缓考'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
