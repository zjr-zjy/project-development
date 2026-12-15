package com.fjut.jw.course.internal.repository;

import com.fjut.jw.course.internal.model.CourseSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * 排课数据访问(C-11)。冲突判定行集:场地维度与教师维度按同学期取行,
 * 周次/节次交叉在内存按周集合判定;唯一键 uk_schedule_slot 为并发兜底。
 */
public interface CourseScheduleRepository
        extends JpaRepository<CourseSchedule, Long>, JpaSpecificationExecutor<CourseSchedule> {

    boolean existsByCourseId(Long courseId);

    /** 同学期同场地的全部排课行(场地占用判定行集) */
    List<CourseSchedule> findBySemesterAndVenueId(String semester, String venueId);

    /** 同学期指定课程集合的全部排课行(教师时间冲突判定行集,自冲突排除) */
    @Query("SELECT s FROM CourseSchedule s"
            + " WHERE s.semester = :semester AND s.courseId IN :courseIds")
    List<CourseSchedule> findBySemesterAndCourseIdIn(@Param("semester") String semester,
                                                     @Param("courseIds") List<Long> courseIds);

    /** 同学期同星期的全部排课行(C-13 空教室占用判定行集) */
    List<CourseSchedule> findBySemesterAndDayOfWeek(String semester, Integer dayOfWeek);

    /** 同学期指定教学班的全部排课行(C-13 教学任务明细) */
    List<CourseSchedule> findByCourseIdAndSemester(Long courseId, String semester);

    /** 同学期同场地的"完全相同"行计数(唯一键前校验,降低并发插入撞键概率) */
    long countByVenueIdAndSemesterAndDayOfWeekAndSectionStartAndWeeks(
            String venueId, String semester, Integer dayOfWeek,
            Integer sectionStart, String weeks);

    /** 按课程集合取全部排课行(二期走查加固,D 选课时间冲突判定行集) */
    List<CourseSchedule> findByCourseIdIn(java.util.Collection<Long> courseIds);

    /** 同学期指定场地集合的全部排课行(二期走查加固,D 选课教室占用判定行集) */
    List<CourseSchedule> findBySemesterAndVenueIdIn(String semester,
                                                    java.util.Collection<String> venueIds);
}
