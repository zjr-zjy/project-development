package com.fjut.jw.grade.internal.application;

import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.ReconcileResult;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 成绩对账(角色 E,E-03):漏建可对账补建,不修改已有成绩。
 * 事件重试保证最终一致,对账是兜底:按课程枚举有效选课(EnrollmentApi.listActiveStudents,
 * D-01 冻结契约),比对 grade 表,缺失的选课记录补建"待录入"成绩。
 *
 * 联调说明(E-03 预开发):
 * (1) EnrollmentApi 的实现按 D-01 计划由 D-03/D-05 交付,当前仓库尚无实现 bean;
 *     为不阻断主上下文启动与他人测试,本类以 ObjectProvider 延迟解析该依赖:
 *     bean 缺失时调用 reconcile 抛出明确异常,D-05 交付后无需改动本类;
 * (2) 任务书设想的无参 reconcile() 需要全量有效选课的枚举来源,而 CourseApi/EnrollmentApi
 *     冻结契约均无全量枚举方法(listOpenCourses 仅覆盖"开放选课"状态课程);本版本提供
 *     reconcile(courseId) 按课程对账,无参版本待与角色 D 协商契约补充(如 EnrollmentApi
 *     增加向后兼容的 listActiveEnrollments())或部署阶段按学期课程清单逐课程调度,不由 E 单方决定;
 * (3) 对账只补建,不修改任何已存在成绩(含已录入/缺考/缓考)。
 */
@Component
public class GradeReconcileService {

    private static final Logger log = LoggerFactory.getLogger(GradeReconcileService.class);

    private final ObjectProvider<EnrollmentApi> enrollmentApiProvider;
    private final GradeRepository gradeRepository;

    public GradeReconcileService(ObjectProvider<EnrollmentApi> enrollmentApiProvider,
                                 GradeRepository gradeRepository) {
        this.enrollmentApiProvider = enrollmentApiProvider;
        this.gradeRepository = gradeRepository;
    }

    /**
     * 按课程对账:有效选课无成绩时补建待录入成绩。
     * 整体单事务执行:课程内任一补建失败则本课程本轮全部回滚,下轮对账重试;
     * 与事件监听的并发窗口由 uk_grade_enrollment 唯一约束兜底,冲突视为已存在,下轮自然跳过。
     *
     * @param courseId 课程主键
     * @return 对账结果(checked/created/failed)
     * @throws IllegalStateException EnrollmentApi 实现尚未交付(D-05)时
     */
    @Transactional
    public ReconcileResult reconcile(Long courseId) {
        EnrollmentApi enrollmentApi = enrollmentApiProvider.getIfAvailable();
        if (enrollmentApi == null) {
            throw new IllegalStateException("EnrollmentApi 实现尚未交付(D-05),按课程对账暂不可用");
        }
        List<EnrollmentStudentDto> students = enrollmentApi.listActiveStudents(courseId);
        Set<Long> existing = gradeRepository
                .findByEnrollmentIdIn(students.stream().map(EnrollmentStudentDto::enrollmentId).toList())
                .stream()
                .map(Grade::getEnrollmentId)
                .collect(Collectors.toSet());
        int created = 0;
        for (EnrollmentStudentDto student : students) {
            if (existing.contains(student.enrollmentId())) {
                continue;
            }
            Grade grade = new Grade();
            grade.setEnrollmentId(student.enrollmentId());
            grade.setStudentId(student.studentId());
            grade.setCourseId(courseId);
            gradeRepository.save(grade);
            created++;
            log.info("对账补建待录入成绩: enrollmentId={}, studentId={}, courseId={}",
                    student.enrollmentId(), student.studentId(), courseId);
        }
        int failed = students.size() - created - existing.size();
        return new ReconcileResult(students.size(), created, failed);
    }
}
