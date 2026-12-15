-- 工号自动生成改造(14 位)连带修复:application 表申请人/审核人工号列放宽,
-- V7007 原定义 VARCHAR(12) 只容纳 6 位旧工号,装不下 T+学院号(2)+专业号(4)+年份(4)+流水(3) 的 14 位自动工号。
ALTER TABLE application
  MODIFY applicant_id VARCHAR(20) NOT NULL COMMENT '申请人教师工号;兼容 6 位旧口径与 14 位自动工号',
  MODIFY reviewer_id  VARCHAR(20) NULL COMMENT '审核人工号;兼容新旧口径';
