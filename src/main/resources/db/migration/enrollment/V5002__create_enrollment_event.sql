-- enrollment 模块基线:选课成功事件本地事件表(角色 D,设计补充)
-- 说明:事件与选课记录同事务写入,写入失败则选课事务回滚;
-- 事务提交后异步投递给成绩模块(角色 E),失败按退避策略重试,系统重启后可继续;
-- last_error 不记录敏感信息;索引 (status, next_retry_at) 供重试任务扫描。
CREATE TABLE enrollment_event (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  event_type    VARCHAR(50)  NOT NULL COMMENT '事件类型,首期为 ENROLLMENT_SUCCEEDED',
  payload       VARCHAR(1000) NOT NULL COMMENT '事件 JSON:studentId、courseId、enrollmentId',
  status        VARCHAR(10)  NOT NULL DEFAULT '待处理' COMMENT '待处理/成功/失败',
  retry_count   INT          NOT NULL DEFAULT 0 COMMENT '已重试次数',
  next_retry_at DATETIME     NULL COMMENT '下次重试时间',
  last_error    VARCHAR(500) NULL COMMENT '最近一次失败原因',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  processed_at  DATETIME     NULL COMMENT '投递成功时间',
  PRIMARY KEY (id),
  KEY idx_enrollment_event_retry (status, next_retry_at),
  CONSTRAINT ck_enrollment_event_status CHECK (status IN ('待处理','成功','失败'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
