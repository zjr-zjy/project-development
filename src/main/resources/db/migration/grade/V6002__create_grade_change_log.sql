-- grade 模块基线:成绩变更留痕表(角色 E)
-- 说明:只追加,不提供更新与删除接口,保留不少于 180 天;
-- 已发布成绩不允许教师修改,管理员修改必须填写原因并同步审计日志(经管理员确认,首期不做审批流);
-- operator_id 引用账户、不建跨模块外键,一致性由应用层保证。
CREATE TABLE grade_change_log (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  grade_id    BIGINT       NOT NULL COMMENT '成绩主键,引用 grade.id',
  old_score   DECIMAL(5,2) NULL COMMENT '修改前成绩,修改前无成绩值为 NULL',
  new_score   DECIMAL(5,2) NULL COMMENT '修改后成绩',
  reason      VARCHAR(200) NOT NULL COMMENT '修改原因,必填',
  operator_id BIGINT       NOT NULL COMMENT '操作管理员账户主键,引用 user_account.id',
  operated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  PRIMARY KEY (id),
  KEY idx_grade_log_grade (grade_id),
  KEY idx_grade_log_time (operated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
