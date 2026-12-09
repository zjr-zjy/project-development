package com.fjut.jw.student.internal.application;

import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.CollegeDto;
import com.fjut.jw.student.internal.model.College;
import com.fjut.jw.student.internal.repository.CollegeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * CollegeApi 实现(B-09):供角色 C/D/E 读取学院编号与名称。
 * 按编号查询不存在时返回 null,由调用方决定兜底;只返回公开 DTO。
 */
@Service
public class CollegeApiImpl implements CollegeApi {

    private final CollegeRepository repository;

    public CollegeApiImpl(CollegeRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CollegeDto> listAll() {
        return repository.findAll(org.springframework.data.domain.Sort.by("collegeNo"))
                .stream().map(this::toDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CollegeDto getByNo(String collegeNo) {
        return repository.findByCollegeNo(collegeNo).map(this::toDto).orElse(null);
    }

    private CollegeDto toDto(College college) {
        return new CollegeDto(String.valueOf(college.getId()), college.getCollegeNo(),
                college.getName(), college.getType());
    }
}
