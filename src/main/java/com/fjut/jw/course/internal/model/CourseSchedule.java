package com.fjut.jw.course.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 排课实体(C-11,course 模块内部):教学班(course.id)的时间与场地安排。
 * 唯一键 uk_schedule_slot 仅兜底完全相同行;周次交叉与节次交叉、教师冲突由 ScheduleService 按周集合判定。
 */
@Entity
@Table(name = "course_schedule")
public class CourseSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 教学班锚点,关联 course.id */
    @Column(name = "course_id", nullable = false)
    private Long courseId;

    /** 学期码,course.semester 冗余列 */
    @Column(nullable = false, length = 20)
    private String semester;

    /** 星期一~星期日 1~7 */
    @Column(name = "day_of_week", nullable = false)
    private Integer dayOfWeek;

    /** 起始节次 1~10 */
    @Column(name = "section_start", nullable = false)
    private Integer sectionStart;

    /** 结束节次 1~10,须不小于起始节次 */
    @Column(name = "section_end", nullable = false)
    private Integer sectionEnd;

    /** 周次表达式,如 1-16 或 1-8,10-16 */
    @Column(nullable = false, length = 100)
    private String weeks;

    /** 场地编号,关联 venue.venue_id */
    @Column(name = "venue_id", nullable = false, length = 8)
    private String venueId;

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public Long getCourseId() {
        return courseId;
    }

    public void setCourseId(Long courseId) {
        this.courseId = courseId;
    }

    public String getSemester() {
        return semester;
    }

    public void setSemester(String semester) {
        this.semester = semester;
    }

    public Integer getDayOfWeek() {
        return dayOfWeek;
    }

    public void setDayOfWeek(Integer dayOfWeek) {
        this.dayOfWeek = dayOfWeek;
    }

    public Integer getSectionStart() {
        return sectionStart;
    }

    public void setSectionStart(Integer sectionStart) {
        this.sectionStart = sectionStart;
    }

    public Integer getSectionEnd() {
        return sectionEnd;
    }

    public void setSectionEnd(Integer sectionEnd) {
        this.sectionEnd = sectionEnd;
    }

    public String getWeeks() {
        return weeks;
    }

    public void setWeeks(String weeks) {
        this.weeks = weeks;
    }

    public String getVenueId() {
        return venueId;
    }

    public void setVenueId(String venueId) {
        this.venueId = venueId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
