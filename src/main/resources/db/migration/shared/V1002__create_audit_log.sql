-- shared 模块基线:审计日志表(NFR-S-05)
-- 只追加,不修改、不删除;保留时间不少于 180 天(由运维按 operated_at 归档)。
CREATE TABLE audit_log (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  operator_id BIGINT       NULL,
  action      VARCHAR(50)  NOT NULL,
  object_type VARCHAR(50)  NULL,
  object_id   BIGINT       NULL,
  result      VARCHAR(20)  NOT NULL COMMENT 'SUCCESS/FAIL',
  detail      VARCHAR(500) NULL,
  ip          VARCHAR(64)  NULL,
  operated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_audit_operator_time (operator_id, operated_at),
  KEY idx_audit_object (object_type, object_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
