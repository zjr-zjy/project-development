-- C-09 学期配置表(角色 C,course 模块):节次时间映射,驱动课表渲染(C-12/C-13/前端 C-14)。
-- 学期起止日期/教学周数/考试周/停课周/当前学期标志等学期主数据由 B-09 的 V7001 semester 表承载,
-- 本表仅补充排课课表维度:每天节次(拍板 1~10 节,默认 5 大节 x 2 小节)与各节起止时间;
-- semester_code 须已存在于学期主数据,由应用层经 SemesterApi 校验(缺失返回 4012),不设跨模块外键。
-- 编号说明:任务书原编号 V4004 作废;实施方案 §2.2 已将 V7003/V7005 定稿给 C-10/C-11,
-- 本节点迁移取未占用段 V7008,管理员已拍板 flyway out-of-order: true。

CREATE TABLE semester_config (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  semester_code VARCHAR(20) NOT NULL COMMENT '学期码,完整学年式,须与 student.semester 主数据一致',
  section_times TEXT        NOT NULL COMMENT '节次时间映射 JSON 紧凑串:[{"no":1,"startTime":"08:00","endTime":"08:45"},...],节次 1~10 连续递增',
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_semester_config_code (semester_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
