package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.repository.SemesterRepository;
import com.fjut.jw.student.internal.web.dto.SemesterCreateRequest;
import com.fjut.jw.student.internal.web.dto.SemesterListDto;
import com.fjut.jw.student.internal.web.dto.SemesterUpdateRequest;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 学期主数据业务(B-09)。学期码创建后不可修改(更新请求不含学期码字段);
 * 结束须晚于开始、考试周起始须在教学周之后(数据库 CHECK 兜底);
 * 当前学期标志全表唯一:置位时先清空旧行再保存,同一事务。
 */
@Service
public class SemesterService {

    private final SemesterRepository repository;

    public SemesterService(SemesterRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public Long create(SemesterCreateRequest request) {
        if (repository.existsBySemesterCode(request.semesterCode())) {
            throw new BusinessException(ErrorCode.SEMESTER_CODE_EXISTS);
        }
        validateDates(request.startDate(), request.endDate(),
                request.teachingWeeks(), request.examStartWeek(), request.breakWeeks());
        Semester semester = new Semester();
        semester.setSemesterCode(request.semesterCode());
        applySemester(semester, request.name(), request.startDate(), request.endDate(),
                request.teachingWeeks(), request.examStartWeek(), request.breakWeeks(),
                request.isCurrent());
        if (request.isCurrent()) {
            repository.clearCurrent();
        }
        return repository.save(semester).getId();
    }

    /**
     * 编辑学期配置;学期码不可修改。置位当前学期须先 clearCurrent(数据库侧清旧行)
     * 再保存本行,顺序不可颠倒,否则 bulk update 会覆盖挂起的本行变更。
     */
    @Transactional
    public void update(Long id, SemesterUpdateRequest request) {
        Semester semester = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学期不存在"));
        validateDates(request.startDate(), request.endDate(),
                request.teachingWeeks(), request.examStartWeek(), request.breakWeeks());
        boolean becameCurrent = request.isCurrent() && !semester.isCurrent();
        if (becameCurrent) {
            repository.clearCurrent();
        }
        applySemester(semester, request.name(), request.startDate(), request.endDate(),
                request.teachingWeeks(), request.examStartWeek(), request.breakWeeks(),
                request.isCurrent());
        repository.save(semester);
    }

    /**
     * 删除学期:当前学期拒绝(2014),须先切换标志。
     */
    @Transactional
    public void delete(Long id) {
        Semester semester = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学期不存在"));
        if (semester.isCurrent()) {
            throw new BusinessException(ErrorCode.SEMESTER_CURRENT_LOCKED);
        }
        repository.delete(semester);
    }

    /**
     * 组合分页查询:学期码精确;按学期码升序。
     */
    @Transactional(readOnly = true)
    public PageResult<SemesterListDto> list(String semesterCode, int page, int size) {
        Specification<Semester> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(semesterCode)) {
                predicates.add(cb.equal(root.get("semesterCode"), semesterCode.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Semester> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100),
                        Sort.by("semesterCode")));
        return PageResult.of(result.map(this::toListDto));
    }

    @Transactional(readOnly = true)
    public SemesterListDto get(Long id) {
        return repository.findById(id).map(this::toListDto)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学期不存在"));
    }

    private void applySemester(Semester semester, String name, LocalDate startDate, LocalDate endDate,
                               Integer teachingWeeks, Integer examStartWeek, String breakWeeks,
                               boolean current) {
        semester.setName(name.trim());
        semester.setStartDate(startDate);
        semester.setEndDate(endDate);
        semester.setTeachingWeeks(teachingWeeks);
        semester.setExamStartWeek(examStartWeek);
        semester.setBreakWeeks(breakWeeks == null || breakWeeks.isBlank() ? null : breakWeeks.trim());
        semester.setCurrent(current);
    }

    /**
     * 日期与周次合法性:结束须晚于开始;考试周起始须在教学周之后;
     * 停课周次须为教学周范围内的正整数(非法走 9000 参数校验)。
     */
    private void validateDates(LocalDate startDate, LocalDate endDate,
                               Integer teachingWeeks, Integer examStartWeek, String breakWeeks) {
        if (!endDate.isAfter(startDate)) {
            throw new BusinessException(ErrorCode.SEMESTER_DATE_INVALID, "结束日期须晚于开始日期");
        }
        if (examStartWeek <= teachingWeeks) {
            throw new BusinessException(ErrorCode.SEMESTER_DATE_INVALID,
                    "考试周起始周次(" + examStartWeek + ")须在教学周数(" + teachingWeeks + ")之后");
        }
        if (breakWeeks != null && !breakWeeks.isBlank()) {
            for (String part : breakWeeks.trim().split(",")) {
                int week;
                try {
                    week = Integer.parseInt(part.trim());
                } catch (NumberFormatException e) {
                    throw new BusinessException(ErrorCode.PARAM_INVALID, "停课周次须为正整数: " + part);
                }
                if (week < 1 || week > teachingWeeks) {
                    throw new BusinessException(ErrorCode.PARAM_INVALID,
                            "停课周次须在 1~" + teachingWeeks + " 范围内: " + week);
                }
            }
        }
    }

    private SemesterListDto toListDto(Semester semester) {
        return new SemesterListDto(String.valueOf(semester.getId()), semester.getSemesterCode(),
                semester.getName(), semester.getStartDate(), semester.getEndDate(),
                semester.getTeachingWeeks(), semester.getExamStartWeek(),
                semester.getBreakWeeks(), semester.isCurrent());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
