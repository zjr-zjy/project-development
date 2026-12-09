-- C-10 课程扩展(角色 C,course 模块):教学班号与学院/专业关联(实施方案 §2.2 定稿编号 V7003)。
-- 教学班号 = 学期-学院号-专业号-教学班序号,如 2026-2027-1-01-0101-2;末段为同学期同专业跨课程递增序号,
-- 由应用层生成(前缀计数),数据库唯一键 uk_course_teaching_class_no 为并发兜底;
-- 一期存量课程不回填,三列均可空,MySQL 唯一键允许多行 NULL,既有课程号与数据不受影响。
-- college_id/major_id 关联 student 模块主数据(B-09),不设跨模块外键,由应用层经 CollegeApi/MajorApi 校验。

ALTER TABLE course
  ADD COLUMN teaching_class_no VARCHAR(40) NULL
    COMMENT '教学班号,学期-学院号-专业号-序号,如 2026-2027-1-01-0101-2;开课时生成,创建后不可修改' AFTER description,
  ADD COLUMN college_id BIGINT NULL
    COMMENT '开课学院主键,关联 student.college.id,应用层校验' AFTER teaching_class_no,
  ADD COLUMN major_id BIGINT NULL
    COMMENT '面向专业主键,关联 student.major.id,应用层校验' AFTER college_id,
  ADD UNIQUE KEY uk_course_teaching_class_no (teaching_class_no);
