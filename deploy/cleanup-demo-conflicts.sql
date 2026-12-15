-- ============================================================================
-- 演示数据清洗脚本(2026-12-14 验收走查拍板,主机 D 维护)
--
-- 背景:选课链路新增实时校验(5010 学分上限 / 5011 时间冲突 / 5012 教室占用)后,
--   ①演示库中"同教室同节次堆叠"的存量排课会触发 5012,导致相关课程全体学生无法选课;
--   ②学生已选记录中超出 20 学分 / 上课时间冲突的部分违反新规则,须按新口径退回。
--
-- 处理内容:
--   第 1 步:重排 course_schedule——全部课程按确定性规则重新分布到(场地×工作日×节次),
--           保证同场地同学期不出现时段交叉;周次统一为 1-16。
--   第 2 步:按(学生,学期)累计学分超 20 的"已选"记录置为"已退"(保留先选的,退回后选的)。
--   第 3 步:学生本人剩余已选课程间的时间冲突,按选课时间贪心保留最早、退回较晚,循环至无冲突。
--   第 4 步:按"已选"计数重算 course.selected_count(等价 C-04 重算口径)。
--   第 5 步:验证查询,三项结果均应为 0。
--
-- 适用:任一含演示数据的库(ECS 演示库 jw_prod / 本地 jw_dev);幂等可重跑。
-- 执行:mysql -u<用户> -p <库名> < deploy/cleanup-demo-conflicts.sql
--
-- 注意:
--   1. 重排会覆盖演示库中的人工排课安排(演示数据为造数产物,拍板同意重排);
--      生产/真实数据请勿直接执行本脚本。
--   2. 执行前建议备份两表:
--      mysqldump -u<用户> -p <库名> course_schedule enrollment > backup_before_cleanup.sql
--   3. venue_booking(场地预约占用账本)是 Y 类申请的账本数据,与本脚本无关,不改动。
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 第 1 步:重排排课,消除教室时段交叉
-- 分配规则:课程按(学期,教师,主键)排序取序号 rn,
--   时段槽位 = (rn-1) % 25 → 25 个基础槽(周一~周五 × 第1-2/3-4/5-6/7-8/9-10节),
--   场地序号 = FLOOR((rn-1)/25) % 可用场地数。
-- 同一槽位的课程落在不同场地;同一场地(同一块)的课程槽位互不相同,故无交叉。
-- 容量边界:课程数 ≤ 25 × 可用场地数(638 间可用时上限 15950 门),超出请先扩场地。
-- ---------------------------------------------------------------------------
DELETE FROM course_schedule;

INSERT INTO course_schedule (course_id, semester, day_of_week, section_start, section_end, weeks, venue_id)
SELECT c.id,
       c.semester,
       FLOOR(((c.rn - 1) % 25) / 5) + 1,
       ((c.rn - 1) % 5) * 2 + 1,
       ((c.rn - 1) % 5) * 2 + 2,
       '1-16',
       v.venue_id
FROM (
    SELECT id, semester, teacher_id,
           ROW_NUMBER() OVER (ORDER BY semester, teacher_id, id) AS rn
    FROM course
) c
JOIN (
    SELECT venue_id, ROW_NUMBER() OVER (ORDER BY venue_id) - 1 AS rn
    FROM venue
    WHERE status = '可用'
) v ON v.rn = FLOOR((c.rn - 1) / 25) % (SELECT COUNT(*) FROM venue WHERE status = '可用');

-- ---------------------------------------------------------------------------
-- 第 2 步:学分上限清洗——同一(学生,学期)累计学分超过 20 的部分置"已退"
-- 口径与后端 5010 一致:按选课时间先后保留,后选的退回;已退记录保留不删行。
-- ---------------------------------------------------------------------------
UPDATE enrollment e
JOIN (
    SELECT t.enrollment_id
    FROM (
        SELECT e2.id AS enrollment_id,
               SUM(c.credits) OVER (
                   PARTITION BY e2.student_id, c.semester
                   ORDER BY e2.enroll_time, e2.id
               ) AS cum_credits
        FROM enrollment e2
        JOIN course c ON c.id = e2.course_id
        WHERE e2.status = '已选'
    ) t
    WHERE t.cum_credits > 20
) bad ON bad.enrollment_id = e.id
SET e.status = '已退',
    e.drop_time = NOW();

-- ---------------------------------------------------------------------------
-- 第 3 步:时间冲突清洗——同一学生同学期剩余"已选"课程间,排课时段
-- (同星期 + 节次相交 + 周次相交)按选课时间贪心:保留最早,退回较晚,循环至无冲突。
-- 简化说明:第 1 步已将全部周次统一为 1-16,故周次必然相交,判定仅按星期与节次;
--           如后续引入多样周次表达式,请改用应用层判定(与 ScheduleService 口径一致)。
-- ---------------------------------------------------------------------------
DELIMITER $$

DROP PROCEDURE IF EXISTS cleanup_student_time_conflicts $$

CREATE PROCEDURE cleanup_student_time_conflicts()
BEGIN
    REPEAT
        UPDATE enrollment e2
        JOIN (
            SELECT late.id AS late_id
            FROM enrollment keep_row
            JOIN enrollment late
              ON late.student_id = keep_row.student_id
             AND keep_row.status = '已选' AND late.status = '已选'
             AND keep_row.id <> late.id
             AND (keep_row.enroll_time, keep_row.id) < (late.enroll_time, late.id)
            JOIN course ck ON ck.id = keep_row.course_id
            JOIN course cl ON cl.id = late.course_id AND ck.semester = cl.semester
            JOIN course_schedule sk
              ON sk.course_id = keep_row.course_id AND sk.semester = ck.semester
            JOIN course_schedule sl
              ON sl.course_id = late.course_id AND sl.semester = cl.semester
             AND sk.day_of_week = sl.day_of_week
             AND sk.section_start <= sl.section_end
             AND sl.section_start <= sk.section_end
        ) bad ON bad.late_id = e2.id
        SET e2.status = '已退',
            e2.drop_time = NOW();
        SET @affected = ROW_COUNT();
    UNTIL @affected = 0
    END REPEAT;
END $$

DELIMITER ;

CALL cleanup_student_time_conflicts();
DROP PROCEDURE IF EXISTS cleanup_student_time_conflicts;

-- ---------------------------------------------------------------------------
-- 第 4 步:重算 selected_count(口径 = status='已选' 计数,等价 C-04)
-- ---------------------------------------------------------------------------
UPDATE course c
LEFT JOIN (
    SELECT course_id, COUNT(*) AS active_n
    FROM enrollment
    WHERE status = '已选'
    GROUP BY course_id
) t ON t.course_id = c.id
SET c.selected_count = COALESCE(t.active_n, 0);

-- ---------------------------------------------------------------------------
-- 第 5 步:验证(三项结果均应为 0,否则请检查数据并重跑)
-- ---------------------------------------------------------------------------
-- 5.1 教室时段交叉(应为 0)
SELECT 'venue_conflicts' AS check_item, COUNT(*) AS violation_count
FROM course_schedule a
JOIN course_schedule b
  ON a.venue_id = b.venue_id AND a.semester = b.semester AND a.id < b.id
 AND a.day_of_week = b.day_of_week
 AND a.section_start <= b.section_end
 AND b.section_start <= a.section_end;

-- 5.2 学生超学分(应为 0)
SELECT 'credit_over_limit' AS check_item, COUNT(*) AS violation_count
FROM (
    SELECT e.student_id, c.semester, SUM(c.credits) AS total_credits
    FROM enrollment e
    JOIN course c ON c.id = e.course_id
    WHERE e.status = '已选'
    GROUP BY e.student_id, c.semester
    HAVING total_credits > 20
) x;

-- 5.3 学生本人时间冲突对(应为 0)
SELECT 'student_time_conflicts' AS check_item, COUNT(*) AS violation_count
FROM enrollment keep_row
JOIN enrollment late
  ON late.student_id = keep_row.student_id
 AND keep_row.status = '已选' AND late.status = '已选'
 AND keep_row.id <> late.id
 AND (keep_row.enroll_time, keep_row.id) < (late.enroll_time, late.id)
JOIN course ck ON ck.id = keep_row.course_id
JOIN course cl ON cl.id = late.course_id AND ck.semester = cl.semester
JOIN course_schedule sk
  ON sk.course_id = keep_row.course_id AND sk.semester = ck.semester
JOIN course_schedule sl
  ON sl.course_id = late.course_id AND sl.semester = cl.semester
 AND sk.day_of_week = sl.day_of_week
 AND sk.section_start <= sl.section_end
 AND sl.section_start <= sk.section_end;
