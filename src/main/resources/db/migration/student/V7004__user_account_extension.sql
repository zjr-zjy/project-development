-- B-10 账户扩展与学籍关联列(角色 B)
-- 1) 账户统一登录口径(开发规范 A-14 / 编号规则全局约定):user_account.username 即工号/学号——
--    学生 12 位学号(入学年份4+专业号4+班次1+班内序号3)、教师 T+学院号(2)+流水(3)、
--    管理员 A+学院位 00(校级教务处)+流水(3);一期 admin 账户保留,兼容旧口径登录。
--    shared 账户/会话/审计模型不做结构性改动(ref_id 继续承载主体 ID),故本脚本无 user_account DDL;
--    5 个管理员种子账户(A00001~A00005)由 B-11 种子数据按 dev profile 提供,不进生产迁移。
-- 2) student 加 college_id/major_id 可空关联列:存量按 major 文本精确匹配 major.name 回填,
--    匹配失败保留 NULL 不阻断迁移(失败清单可随时按 major_id IS NULL 查得,应用层回填服务另行审计);
--    新数据强制关联:导入按学院号/专业号编号校验后写入,手工新增接口同样接受编号落库。
-- 3) teacher 加 college_id 可空关联列:存量按 department 文本精确匹配 college.name 回填;
--    教师学院归属 API 于 B-12 落地,此后新数据强制归属(实施方案拍板 7.2 的 NOT NULL 语义由应用层承载)。
-- 4) 学籍状态字典扩展:延毕(拍板"学号 12 位 + 延毕生保留原学号、状态单独标记"),
--    B-11 种子含 2 个延毕年级,须先放开 CHECK;状态机同步允许 在读<->延毕 与 延毕->退学/毕业。

ALTER TABLE student
  ADD COLUMN college_id BIGINT NULL COMMENT '所属学院,关联 college.id;存量回填失败保留 NULL,新数据强制关联',
  ADD COLUMN major_id BIGINT NULL COMMENT '所属专业,关联 major.id;存量回填失败保留 NULL,新数据强制关联',
  ADD KEY idx_student_college_id (college_id),
  ADD KEY idx_student_major_id (major_id);

ALTER TABLE teacher
  ADD COLUMN college_id BIGINT NULL COMMENT '所属学院,关联 college.id;B-12 教师学院归属落地后新数据强制',
  ADD KEY idx_teacher_college_id (college_id);

ALTER TABLE student DROP CONSTRAINT ck_student_status;
ALTER TABLE student
  ADD CONSTRAINT ck_student_status CHECK (status IN ('在读','休学','延毕','退学','毕业'));

-- 存量回填:按文本精确匹配(专业名/学院名在主数据种子中唯一);匹配失败保留 NULL,不阻断迁移
UPDATE student s JOIN major m ON m.name = s.major
  SET s.major_id = m.id, s.college_id = m.college_id
  WHERE s.major_id IS NULL;

UPDATE teacher t JOIN college c ON c.name = t.department
  SET t.college_id = c.id
  WHERE t.college_id IS NULL;
