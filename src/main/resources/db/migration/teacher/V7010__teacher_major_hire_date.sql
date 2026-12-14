-- 工号自动生成改造:教师增加专业归属与入职时间(管理员新增教师时选择学院+专业+入职时间,工号系统生成)。
-- 工号规则:T+学院号(2位)+专业号(4位)+入职年份(4位)+流水(3位),共 14 位,流水按"学院+专业+入职年份"前缀递增。
-- 两列均可空:存量种子教师(SeedDataRunner 直插与显式工号造数)不受影响,新教师经前端必填落库。
ALTER TABLE teacher
  ADD COLUMN major_id  BIGINT NULL COMMENT '所属专业(major.id);自动生成工号的新教师必填,显式工号造数可为空' AFTER college_id,
  ADD COLUMN hire_date DATE   NULL COMMENT '入职时间;参与自动工号生成(取年份),新教师必填,存量为空' AFTER major_id;
