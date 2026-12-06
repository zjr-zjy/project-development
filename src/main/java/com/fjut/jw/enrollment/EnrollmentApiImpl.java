package com.fjut.jw.enrollment;

import com.fjut.jw.enrollment.internal.domain.EnrollmentStatus;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentBasicDto;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * EnrollmentApi 实现(D-05):供角色 C/E 使用选课数据。
 * 只统计/返回"已选"有效记录,已退记录不计入;学生基本信息经 StudentApi 组合,
 * 不返回手机号等敏感字段;enrollment 表仅本模块可访问。
 */
@Component
public class EnrollmentApiImpl implements EnrollmentApi {

    private final EnrollmentRepository repository;
    private final StudentApi studentApi;

    public EnrollmentApiImpl(EnrollmentRepository repository, StudentApi studentApi) {
        this.repository = repository;
        this.studentApi = studentApi;
    }

    @Override
    @Transactional(readOnly = true)
    public long countActiveByCourse(Long courseId) {
        return repository.countByCourseIdAndStatus(courseId, EnrollmentStatus.ENROLLED.label());
    }

    @Override
    @Transactional(readOnly = true)
    public List<EnrollmentStudentDto> listActiveStudents(Long courseId) {
        return repository
                .findByCourseIdAndStatusOrderByEnrollTimeAsc(courseId, EnrollmentStatus.ENROLLED.label())
                .stream()
                .map(enrollment -> {
                    StudentBasicDto basic = studentApi.getBasic(enrollment.getStudentId());
                    return new EnrollmentStudentDto(
                            enrollment.getId(),
                            enrollment.getStudentId(),
                            basic.studentNo(),
                            basic.name(),
                            basic.className());
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(Long studentId, Long courseId) {
        return repository.existsByStudentIdAndCourseIdAndStatus(
                studentId, courseId, EnrollmentStatus.ENROLLED.label());
    }
}
