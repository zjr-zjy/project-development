-- 走查拍板(2026-12-12):学期配置支持按学院差异化,每个学院可有独立节次时间映射,
-- 初始状态一致(未携带映射时用系统默认 10 节);college_id 为 NULL 表示全局默认配置行,
-- 课表渲染/排课校验等既有消费方不带学院上下文时仍读全局默认行,行为不变。
-- 编号说明:course 模块二期段已用至 V7008,本迁移取 V7009,管理员已拍板 flyway out-of-order: true。

ALTER TABLE semester_config
  ADD COLUMN college_id BIGINT NULL COMMENT '适用学院,关联 college.id;NULL=全局默认配置(初始状态,全学院共用)',
  DROP KEY uk_semester_config_code,
  ADD UNIQUE KEY uk_semester_config_sem_college (semester_code, college_id),
  ADD KEY idx_semester_config_college (college_id);
