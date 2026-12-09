-- B-09 学籍主数据三表:学院/专业/学期(角色 B)
-- 学院号两位数字全校唯一,00=校级教务处哨兵行;专业号=学院号(2位)+院内序号(2位),
-- moe_code 为教育部标准专业代码对照列;学期码为完整学年式(如 2026-2027-1),
-- 16 教学周、考试周自第 17 周起、停课周次存逗号分隔列表;当前学期标志全表至多一行,由应用层强制。
-- 种子数据:4 学院(00/01/02/03)+30 专业,清单与《学校开设专业及专业号》编号体系定稿逐项一致。

CREATE TABLE college (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  college_no  VARCHAR(2)   NOT NULL COMMENT '学院号,两位数字,全校唯一;00=校级教务处',
  name        VARCHAR(100) NOT NULL,
  type        VARCHAR(10)  NOT NULL DEFAULT '学院' COMMENT '学院/教务处',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_college_no (college_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE major (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  major_no    VARCHAR(4)   NOT NULL COMMENT '专业号=学院号(2位)+院内序号(2位),全校唯一',
  name        VARCHAR(100) NOT NULL,
  moe_code    VARCHAR(10)  NOT NULL COMMENT '教育部标准专业代码,如 080901、080910T',
  college_id  BIGINT       NOT NULL COMMENT '所属学院,关联 college.id',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_major_no (major_no),
  UNIQUE KEY uk_major_moe_code (moe_code),
  KEY idx_major_college (college_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE semester (
  id               BIGINT       NOT NULL AUTO_INCREMENT,
  semester_code    VARCHAR(20)  NOT NULL COMMENT '学期码,完整学年式,如 2026-2027-1',
  name             VARCHAR(100) NOT NULL COMMENT '学期名称,如 2026-2027学年 第1学期',
  start_date       DATE         NOT NULL,
  end_date         DATE         NOT NULL,
  teaching_weeks   SMALLINT     NOT NULL DEFAULT 16 COMMENT '教学周数',
  exam_start_week  SMALLINT     NOT NULL DEFAULT 17 COMMENT '考试周起始周次,第17周起',
  break_weeks      VARCHAR(200) NULL COMMENT '停课周次,逗号分隔,如 10,11',
  is_current       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '当前学期标志,全表至多一行=1(应用层强制)',
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_semester_code (semester_code),
  CONSTRAINT ck_semester_dates CHECK (end_date > start_date),
  CONSTRAINT ck_semester_weeks CHECK (teaching_weeks > 0),
  CONSTRAINT ck_semester_exam CHECK (exam_start_week > teaching_weeks)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO college (college_no, name, type) VALUES
('00', '校级教务处', '教务处'),
('01', '计算机学院', '学院'),
('02', '经济学院', '学院'),
('03', '外语学院', '学院');

INSERT INTO major (major_no, name, moe_code, college_id) VALUES
('0101', '计算机科学与技术',   '080901',  (SELECT id FROM college WHERE college_no = '01')),
('0102', '软件工程',           '080902',  (SELECT id FROM college WHERE college_no = '01')),
('0103', '网络工程',           '080903',  (SELECT id FROM college WHERE college_no = '01')),
('0104', '物联网工程',         '080905',  (SELECT id FROM college WHERE college_no = '01')),
('0105', '数字媒体技术',       '080906',  (SELECT id FROM college WHERE college_no = '01')),
('0106', '数据科学与大数据技术', '080910T', (SELECT id FROM college WHERE college_no = '01')),
('0107', '智能科学与技术',     '080907T', (SELECT id FROM college WHERE college_no = '01')),
('0108', '信息安全',           '080904K', (SELECT id FROM college WHERE college_no = '01')),
('0109', '人工智能',           '080717T', (SELECT id FROM college WHERE college_no = '01')),
('0110', '信息与计算科学',     '070102',  (SELECT id FROM college WHERE college_no = '01')),
('0201', '经济学',             '020101K', (SELECT id FROM college WHERE college_no = '02')),
('0202', '经济统计学',         '020102',  (SELECT id FROM college WHERE college_no = '02')),
('0203', '数字经济',           '020109T', (SELECT id FROM college WHERE college_no = '02')),
('0204', '财政学',             '020201K', (SELECT id FROM college WHERE college_no = '02')),
('0205', '税收学',             '020202',  (SELECT id FROM college WHERE college_no = '02')),
('0206', '金融学',             '020301K', (SELECT id FROM college WHERE college_no = '02')),
('0207', '金融工程',           '020302',  (SELECT id FROM college WHERE college_no = '02')),
('0208', '保险学',             '020303',  (SELECT id FROM college WHERE college_no = '02')),
('0209', '投资学',             '020304',  (SELECT id FROM college WHERE college_no = '02')),
('0210', '国际经济与贸易',     '020401',  (SELECT id FROM college WHERE college_no = '02')),
('0301', '英语',               '050201',  (SELECT id FROM college WHERE college_no = '03')),
('0302', '俄语',               '050202',  (SELECT id FROM college WHERE college_no = '03')),
('0303', '德语',               '050203',  (SELECT id FROM college WHERE college_no = '03')),
('0304', '法语',               '050204',  (SELECT id FROM college WHERE college_no = '03')),
('0305', '西班牙语',           '050205',  (SELECT id FROM college WHERE college_no = '03')),
('0306', '葡萄牙语',           '050206',  (SELECT id FROM college WHERE college_no = '03')),
('0307', '日语',               '050207',  (SELECT id FROM college WHERE college_no = '03')),
('0308', '朝鲜语',             '050209',  (SELECT id FROM college WHERE college_no = '03')),
('0309', '翻译',               '050261T', (SELECT id FROM college WHERE college_no = '03')),
('0310', '商务英语',           '050262T', (SELECT id FROM college WHERE college_no = '03'));
