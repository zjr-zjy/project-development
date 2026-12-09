-- application 模块基线:通用申请表 + 附件表 + 场地占用账本(角色 D,D-09)
-- 说明:app_id = SQ + 类别码(1位) + 日期(6位yyMMdd) + 当日流水(3位),如 SQX251208001;
-- payload JSON 存各类型结构化字段,不在申请表上为每种申请建列;
-- 状态机:PENDING 待审核 → APPROVED 通过(副作用同事务立即执行) / REJECTED 驳回(原因必填);
--         PENDING → WITHDRAWN 已撤回(仅申请人本人,仅待审核可撤);
-- 跨模块不建数据库外键:applicant_id/reviewer_id 引用教师工号,venue_id 引用 V7002 场地表,一致性由应用层保证。
CREATE TABLE application (
  app_id        VARCHAR(12)  NOT NULL COMMENT '申请号:SQ+类别码(X/T/Y/C/R/M)+日期(6位)+当日流水(3位)',
  type          CHAR(1)      NOT NULL COMMENT 'X新开课/T调停课/Y场地预约/C场地撤销/R成绩返回/M信息修改',
  applicant_id  VARCHAR(12)  NOT NULL COMMENT '申请人教师工号;管理员与学生无申请入口,接口层统一返回 7004',
  payload       JSON         NOT NULL COMMENT '各类型结构化字段(X:课程名/学时学分/面向专业;T:原课+现课,可空=纯停课;Y:venue_id+日期+节次+理由;C:booking引用;R:教学班+理由;M:字段变更数组+理由)',
  status        ENUM('PENDING','APPROVED','REJECTED','WITHDRAWN') NOT NULL DEFAULT 'PENDING' COMMENT '待审核/通过/驳回/已撤回',
  reviewer_id   VARCHAR(12)  NULL COMMENT '审核人工号,通过或驳回时记录',
  review_time   DATETIME     NULL COMMENT '审核时间',
  reject_reason VARCHAR(200) NULL COMMENT '驳回原因,驳回时必填(应用层校验)',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (app_id),
  KEY idx_application_type_status (type, status),
  KEY idx_application_applicant (applicant_id, status),
  CONSTRAINT ck_application_type CHECK (type IN ('X','T','Y','C','R','M'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE attachment (
  file_id      BIGINT       NOT NULL AUTO_INCREMENT,
  app_id       VARCHAR(12)  NOT NULL COMMENT '所属申请;仅 type=M(个人信息修改)允许附件(应用层校验)',
  file_name    VARCHAR(100) NOT NULL COMMENT '用户原始文件名,仅展示用',
  storage_path VARCHAR(200) NOT NULL COMMENT '相对存储路径 {yyyyMM}/{uuid}.{ext},经 AttachmentStore 生成与解析,防路径穿越',
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (file_id),
  KEY idx_attachment_app (app_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE venue_booking (
  booking_id   BIGINT      NOT NULL AUTO_INCREMENT,
  app_id       VARCHAR(12) NOT NULL COMMENT 'Y 类申请通过时创建;C 类申请引用撤销,仅原申请人可撤,管理员不可代撤',
  venue_id     CHAR(8)     NOT NULL COMMENT '场地编号,引用 V7002 场地表,应用层保证存在',
  book_date    DATE        NOT NULL COMMENT '占用日期,单日占用',
  start_period TINYINT     NOT NULL COMMENT '起始节次 1~10',
  end_period   TINYINT     NOT NULL COMMENT '结束节次 1~10,不早于起始节次',
  status       ENUM('ACTIVE','CANCELLED') NOT NULL DEFAULT 'ACTIVE' COMMENT '占用中/已撤销',
  created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (booking_id),
  UNIQUE KEY uk_venue_booking_venue_date_period (venue_id, book_date, start_period),
  KEY idx_venue_booking_app (app_id),
  CONSTRAINT ck_venue_booking_period CHECK (start_period BETWEEN 1 AND 10 AND end_period BETWEEN 1 AND 10 AND start_period <= end_period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
