package com.fjut.jw.student.internal.application;

import com.fjut.jw.student.SemesterApi;
import com.fjut.jw.student.SemesterDto;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.repository.SemesterRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * SemesterApi 实现(B-09):供角色 C 学期配置与排课、角色 E 统计等场景读取学期配置。
 * 当前学期未维护或按码查询不存在时返回 null,由调用方按既有口径兜底;只返回公开 DTO。
 */
@Service
public class SemesterApiImpl implements SemesterApi {

    private final SemesterRepository repository;

    public SemesterApiImpl(SemesterRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SemesterDto> listAll() {
        return repository.findAll(Sort.by("semesterCode")).stream().map(this::toDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public SemesterDto getCurrent() {
        return repository.findByCurrentTrue().map(this::toDto).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public SemesterDto getByCode(String semesterCode) {
        return repository.findBySemesterCode(semesterCode).map(this::toDto).orElse(null);
    }

    private SemesterDto toDto(Semester semester) {
        return new SemesterDto(String.valueOf(semester.getId()), semester.getSemesterCode(),
                semester.getName(), semester.getStartDate(), semester.getEndDate(),
                semester.getTeachingWeeks(), semester.getExamStartWeek(),
                semester.getBreakWeeks(), semester.isCurrent());
    }
}
