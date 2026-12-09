-- V7006:成绩分项扩展(角色 E,二期 E-11,号段 V7xxx)
-- 说明:一期 grade 表加四分项列(可空,非空值 0~100 CHECK 兜底,应用层 6011 校验);
-- score 语义变为"总评":四分项全非空时按课程比例加权重算(四舍五入取整),比例未设课程保持一期单列总分模式;
-- grade_ratio 课程级比例表:course_id 存课程号(一期 course_no / 二期 K 规则 7 位)为主键但不带外键,
-- 'DEFAULT' 哨兵行为学校默认模板(课程未配置比例时兜底生效);四权重 DECIMAL(5,2) 各 0~100 且合计=100 CHECK;
-- locked 随该课程成绩首次发布置 1,发布后改动返回 6010(改动需走成绩提交返回申请);
-- 实验权重可为 0(无实验环节课程);分项 6011/实验仅教师 6012 由 E-12 录入改造启用。
ALTER TABLE grade
  ADD COLUMN homework_score   DECIMAL(5,1) NULL COMMENT '作业成绩 0~100,可空',
  ADD COLUMN routine_score    DECIMAL(5,1) NULL COMMENT '平时成绩 0~100,可空',
  ADD COLUMN experiment_score DECIMAL(5,1) NULL COMMENT '实验成绩 0~100,仅教师角色可写(应用层 6012),管理员代录锁定留空',
  ADD COLUMN final_score      DECIMAL(5,1) NULL COMMENT '期末成绩 0~100,可空';

ALTER TABLE grade
  ADD CONSTRAINT ck_grade_component CHECK (
    (homework_score   IS NULL OR (homework_score   >= 0 AND homework_score   <= 100)) AND
    (routine_score    IS NULL OR (routine_score    >= 0 AND routine_score    <= 100)) AND
    (experiment_score IS NULL OR (experiment_score >= 0 AND experiment_score <= 100)) AND
    (final_score      IS NULL OR (final_score      >= 0 AND final_score      <= 100)));

CREATE TABLE grade_ratio (
  course_id         VARCHAR(7)   NOT NULL COMMENT '课程号,DEFAULT 哨兵行为学校默认模板;主键不带外键,一致性由应用层保证',
  homework_weight   DECIMAL(5,2) NOT NULL COMMENT '作业权重 0~100',
  routine_weight    DECIMAL(5,2) NOT NULL COMMENT '平时权重 0~100',
  experiment_weight DECIMAL(5,2) NOT NULL COMMENT '实验权重 0~100,可为 0(无实验环节课程)',
  final_weight      DECIMAL(5,2) NOT NULL COMMENT '期末权重 0~100',
  locked            TINYINT      NOT NULL DEFAULT 0 COMMENT '1=已随该课程成绩首次发布锁定,改动走成绩返回申请(6010)',
  updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (course_id),
  CONSTRAINT ck_ratio_weight CHECK (
    homework_weight   >= 0 AND homework_weight   <= 100 AND
    routine_weight    >= 0 AND routine_weight    <= 100 AND
    experiment_weight >= 0 AND experiment_weight <= 100 AND
    final_weight      >= 0 AND final_weight      <= 100),
  CONSTRAINT ck_ratio_sum CHECK (
    homework_weight + routine_weight + experiment_weight + final_weight = 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 学校默认模板哨兵行(兜底生效):作业 20 / 平时 10 / 实验 20 / 期末 50,管理员可调整
INSERT INTO grade_ratio (course_id, homework_weight, routine_weight, experiment_weight, final_weight, locked)
VALUES ('DEFAULT', 20.00, 10.00, 20.00, 50.00, 0);
